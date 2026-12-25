#include "dsd.h"

#include <cmath>
#include <cstring>
#include <unistd.h>

namespace {

uint8_t reverseBits(uint8_t b) {
    b = (uint8_t) ((b & 0xF0) >> 4 | (b & 0x0F) << 4);
    b = (uint8_t) ((b & 0xCC) >> 2 | (b & 0x33) << 2);
    b = (uint8_t) ((b & 0xAA) >> 1 | (b & 0x55) << 1);
    return b;
}

bool readAt(int fd, int64_t pos, void *buf, size_t len) {
    auto *p = static_cast<uint8_t *>(buf);
    while (len > 0) {
        ssize_t n = pread(fd, p, len, (off_t) pos);
        if (n <= 0) return false;
        p += n; pos += n; len -= (size_t) n;
    }
    return true;
}

uint32_t le32(const uint8_t *p) { return p[0] | p[1] << 8 | p[2] << 16 | (uint32_t) p[3] << 24; }
uint64_t le64(const uint8_t *p) { return le32(p) | (uint64_t) le32(p + 4) << 32; }
uint32_t be32(const uint8_t *p) { return (uint32_t) p[0] << 24 | p[1] << 16 | p[2] << 8 | p[3]; }
uint64_t be64(const uint8_t *p) { return (uint64_t) be32(p) << 32 | be32(p + 4); }
uint16_t be16(const uint8_t *p) { return (uint16_t) (p[0] << 8 | p[1]); }
constexpr int64_t kMaxChunk = int64_t(1) << 40;

} // namespace

int dsdDecimationFor(int dsdRate) {
    int base = (dsdRate % 48000 == 0) ? 96000 : 88200;
    int d = (int) std::lround((double) dsdRate / base);
    d = (d / 8) * 8;
    return d < 8 ? 8 : d;
}

void DsdDecimator::init(int channels, int dsdRate, int decimation) {
    channels_ = channels;
    step_ = decimation / 8;
    nb_ = decimation * 8;              // filter length: 64 * decimation taps
    const int taps = nb_ * 8;
    // 24 kHz cut-off: flat to 20 kHz, and the stop band starts below the output Nyquist frequency.
    const double fc = 24000.0 / dsdRate;
    std::vector<double> h(taps);
    double sum = 0;
    const double mid = (taps - 1) / 2.0;
    for (int n = 0; n < taps; n++) {
        double x = n - mid;
        double sinc = x == 0 ? 2 * fc : std::sin(2 * M_PI * fc * x) / (M_PI * x);
        double w = 0.42 - 0.5 * std::cos(2 * M_PI * n / (taps - 1)) + 0.08 * std::cos(4 * M_PI * n / (taps - 1));
        h[n] = sinc * w;
        sum += h[n];
    }
    for (double &v : h) v /= sum;
    table_.assign((size_t) nb_ * 256, 0.f);
    for (int j = 0; j < nb_; j++) {
        for (int b = 0; b < 256; b++) {
            double acc = 0;
            for (int k = 0; k < 8; k++) acc += ((b >> (7 - k)) & 1 ? 1.0 : -1.0) * h[j * 8 + k];
            table_[(size_t) j * 256 + b] = (float) acc;
        }
    }
    hist_.assign(channels, std::vector<uint8_t>((size_t) nb_ * 2, 0x69)); // 0x69 = DSD silence pattern
    reset();
}

void DsdDecimator::reset() {
    for (auto &h : hist_) std::fill(h.begin(), h.end(), (uint8_t) 0x69);
    pos_ = 0;
    count_ = 0;
}

bool DsdDecimator::feed(const uint8_t *bytes, float *out) {
    for (int c = 0; c < channels_; c++) {
        hist_[c][pos_] = bytes[c];
        hist_[c][pos_ + nb_] = bytes[c];
    }
    pos_ = (pos_ + 1) % nb_;
    if (++count_ < step_) return false;
    count_ = 0;
    for (int c = 0; c < channels_; c++) {
        const uint8_t *win = hist_[c].data() + pos_;  // oldest .. newest
        const float *t = table_.data();
        // Four sums side by side: one running float sum makes every add wait for the last. nb_ is a multiple of 64.
        float a0 = 0, a1 = 0, a2 = 0, a3 = 0;
        for (int j = 0; j < nb_; j += 4, t += 1024) {
            a0 += t[win[j]];
            a1 += t[256 + win[j + 1]];
            a2 += t[512 + win[j + 2]];
            a3 += t[768 + win[j + 3]];
        }
        out[c] = (a0 + a1) + (a2 + a3);
    }
    return true;
}

bool DsdFile::open(int fd) {
    fd_ = fd;
    uint8_t magic[4];
    if (!readAt(fd, 0, magic, 4)) return false;
    bool ok = false;
    if (!memcmp(magic, "DSD ", 4)) ok = openDsf();
    else if (!memcmp(magic, "FRM8", 4)) ok = openDff();
    // The bounds keep a damaged header from asking for a huge filter or reporting a negative length.
    if (!ok || channels_ < 1 || channels_ > 8 || dsdRate_ < 352800 || dsdRate_ > 50000000 || bytesPerChannel_ <= 0) return false;
    decimation_ = dsdDecimationFor(dsdRate_);
    dec_.init(channels_, dsdRate_, decimation_);
    group_.resize((size_t) groupBytes_ * channels_);
    return seek(0);
}

bool DsdFile::openDsf() {
    uint8_t h[28];
    if (!readAt(fd_, 0, h, 28)) return false;
    int64_t pos = (int64_t) le64(h + 4);
    uint8_t fmt[52];
    if (!readAt(fd_, pos, fmt, 52) || memcmp(fmt, "fmt ", 4)) return false;
    channels_ = (int) le32(fmt + 24);
    dsdRate_ = (int) le32(fmt + 28);
    lsbFirst_ = le32(fmt + 32) == 1;
    bytesPerChannel_ = (int64_t) (le64(fmt + 36) / 8);
    groupBytes_ = (int) le32(fmt + 44);
    if (groupBytes_ <= 0 || groupBytes_ > (1 << 20)) return false;
    pos += (int64_t) le64(fmt + 4);
    uint8_t data[12];
    if (!readAt(fd_, pos, data, 12) || memcmp(data, "data", 4)) return false;
    dataStart_ = pos + 12;
    dsf_ = true;
    return true;
}

bool DsdFile::openDff() {
    uint8_t h[16];
    if (!readAt(fd_, 0, h, 16) || memcmp(h + 12, "DSD ", 4)) return false;
    int64_t end = 12 + (int64_t) be64(h + 4);
    int64_t pos = 16;
    bool compressed = false;
    while (pos + 12 <= end) {
        uint8_t ck[12];
        if (!readAt(fd_, pos, ck, 12)) return false;
        int64_t size = (int64_t) be64(ck + 4);
        if (size < 0 || size > kMaxChunk) return false;  // would loop on itself or overflow
        int64_t body = pos + 12;
        if (!memcmp(ck, "PROP", 4)) {
            int64_t p = body + 4, propEnd = body + size;  // skip "SND "
            while (p + 12 <= propEnd) {
                uint8_t sub[12];
                if (!readAt(fd_, p, sub, 12)) return false;
                int64_t ss = (int64_t) be64(sub + 4);
                if (ss < 0 || ss > kMaxChunk) return false;
                uint8_t v[4];
                if (!memcmp(sub, "FS  ", 4) && readAt(fd_, p + 12, v, 4)) dsdRate_ = (int) be32(v);
                else if (!memcmp(sub, "CHNL", 4) && readAt(fd_, p + 12, v, 2)) channels_ = be16(v);
                else if (!memcmp(sub, "CMPR", 4) && readAt(fd_, p + 12, v, 4)) compressed = memcmp(v, "DSD ", 4) != 0;
                p += 12 + ss + (ss & 1);
            }
        } else if (!memcmp(ck, "DSD ", 4)) {
            dataStart_ = body;
            bytesPerChannel_ = channels_ > 0 ? size / channels_ : 0;
            break;
        }
        pos = body + size + (size & 1);
    }
    if (compressed || dataStart_ == 0) return false;  // DST-compressed DFF is not supported
    dsf_ = false;
    lsbFirst_ = false;
    groupBytes_ = 4096;
    return true;
}

bool DsdFile::loadGroup(int64_t group) {
    if (group == loadedGroup_) return true;
    int64_t start = dataStart_ + group * groupBytes_ * channels_;
    size_t len = (size_t) groupBytes_ * channels_;
    std::fill(group_.begin(), group_.end(), (uint8_t) 0x69);
    loadedGroup_ = -1;  // the buffer no longer holds the old group, even if this read fails
    // The last group may be short: read what exists.
    auto *p = group_.data();
    size_t done = 0;
    while (done < len) {
        ssize_t n = pread(fd_, p + done, len - done, (off_t) (start + (int64_t) done));
        if (n <= 0) break;
        done += (size_t) n;
    }
    if (done == 0) return false;
    if (lsbFirst_) for (size_t i = 0; i < done; i++) p[i] = reverseBits(p[i]);
    loadedGroup_ = group;
    return true;
}

uint8_t DsdFile::byteAt(int channel, int offset) const {
    return dsf_ ? group_[(size_t) channel * groupBytes_ + offset] : group_[(size_t) offset * channels_ + channel];
}

int DsdFile::read(float *out, int maxFrames) {
    int frames = 0;
    uint8_t bytes[8];
    while (frames < maxFrames && cursor_ < bytesPerChannel_) {
        int64_t group = cursor_ / groupBytes_;
        if (!loadGroup(group)) break;
        int off = (int) (cursor_ % groupBytes_);
        for (int c = 0; c < channels_; c++) bytes[c] = byteAt(c, off);
        cursor_++;
        if (dec_.feed(bytes, out + (size_t) frames * channels_)) frames++;
    }
    return frames;
}

bool DsdFile::seek(int64_t frame) {
    int64_t target = frame * (decimation_ / 8);
    if (target > bytesPerChannel_) target = bytesPerChannel_;
    // Warm the filter with the bytes just before the target so output starts cleanly.
    int64_t warm = target - dec_.historyBytes();
    if (warm < 0) warm = 0;
    dec_.reset();
    cursor_ = warm;
    uint8_t bytes[8];
    float scratch[8];
    while (cursor_ < target) {
        if (!loadGroup(cursor_ / groupBytes_)) return false;
        int off = (int) (cursor_ % groupBytes_);
        for (int c = 0; c < channels_; c++) bytes[c] = byteAt(c, off);
        cursor_++;
        dec_.feed(bytes, scratch);
    }
    // Keep the warmed history but count output frames from the target position.
    dec_.resetPhase();
    return true;
}
