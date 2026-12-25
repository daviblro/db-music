// The "custom decoder": Monkey's Audio (.ape), WavPack (.wv, including WavPack DSD)
// and DSD (.dsf / .dff). Every format is decoded to interleaved 32-bit float PCM.

#include <sys/stat.h>
#include <unistd.h>
#include <algorithm>
#include <cstdio>
#include <cstring>
#include <memory>
#include <string>
#include <vector>

#include "All.h"
#include "MACLib.h"
#include "IAPETag.h"
#include "IAPEIO.h"
#include "wavpack.h"
#include "dsd.h"

#include "decoder.h"

namespace {

enum Kind { KIND_NONE = 0, KIND_APE = 1, KIND_WAVPACK = 2, KIND_DSD = 3 };

// Both libraries read through the descriptor that is already open. Opening /proc/self/fd/N instead is a new open()
// checked against the app's own rights, which refuses files it may only reach through a folder grant.

ssize_t preadFully(int fd, void *buf, size_t len, int64_t pos) {
    size_t done = 0;
    while (done < len) {
        ssize_t n = pread64(fd, static_cast<uint8_t *>(buf) + done, len - done, pos + (int64_t) done);
        if (n <= 0) break;
        done += (size_t) n;
    }
    return (ssize_t) done;
}

int64_t fileSize(int fd) {
    struct stat st{};
    return fstat(fd, &st) == 0 && S_ISREG(st.st_mode) ? (int64_t) st.st_size : 0;
}

class ApeFdIO : public APE::IAPEIO {
public:
    explicit ApeFdIO(int fd) : fd_(fd) {}
    int Open(const APE::str_utfn *, bool) override { return APE_ERROR_SUCCESS; }
    int Close() override { return APE_ERROR_SUCCESS; }
    int Read(void *buf, APE::int64 n, APE::int64 *got) override {
        const ssize_t done = preadFully(fd_, buf, (size_t) n, pos_);
        pos_ += done;
        if (got) *got = done;
        return done == 0 && n > 0 ? APE_ERROR_IO_READ : APE_ERROR_SUCCESS;
    }
    int Write(const void *, APE::int64, APE::int64 *) override { return APE_ERROR_IO_WRITE; }
    int Seek(APE::int64 p, APE::SeekMethod method) override {
        // Offsets from the end always go backwards, as in the library's own file IO.
        const APE::int64 to = method == APE::SeekFileBegin ? p
            : method == APE::SeekFileCurrent ? pos_ + p : GetSize() - (p < 0 ? -p : p);
        if (to < 0) return APE_ERROR_UNDEFINED;
        pos_ = to;
        return APE_ERROR_SUCCESS;
    }
    int Create(const APE::str_utfn *) override { return APE_ERROR_UNDEFINED; }
    int Delete() override { return APE_ERROR_UNDEFINED; }
    int SetEOF() override { return APE_ERROR_UNDEFINED; }
    unsigned char *GetBuffer(int *) override { return nullptr; }
    APE::int64 GetPosition() override { return pos_; }
    APE::int64 GetSize() override { return fileSize(fd_); }

private:
    int fd_;
    APE::int64 pos_ = 0;
};

struct WvStream {
    int fd = -1;
    int64_t pos = 0;
};

WvStream *wvs(void *id) { return static_cast<WvStream *>(id); }

int32_t wvRead(void *id, void *data, int32_t n) {
    const ssize_t done = preadFully(wvs(id)->fd, data, (size_t) n, wvs(id)->pos);
    wvs(id)->pos += done;
    return (int32_t) done;
}
int64_t wvTell(void *id) { return wvs(id)->pos; }
int wvSeekTo(void *id, int64_t pos) {
    if (pos < 0) return -1;
    wvs(id)->pos = pos;
    return 0;
}
int64_t wvLength(void *id) { return fileSize(wvs(id)->fd); }
int wvSeekBy(void *id, int64_t delta, int mode) {
    const int64_t base = mode == SEEK_SET ? 0 : mode == SEEK_CUR ? wvs(id)->pos : wvLength(id);
    return wvSeekTo(id, base + delta);
}
// libwavpack only ever pushes back the byte it has just read.
int wvPushBack(void *id, int c) {
    wvs(id)->pos--;
    return c;
}
int wvCanSeek(void *id) { return wvLength(id) > 0; }

// read, write, tell, seek absolute, seek relative, push back, length, can seek, truncate, close
WavpackStreamReader64 wvReader = {
    wvRead, nullptr, wvTell, wvSeekTo, wvSeekBy, wvPushBack, wvLength, wvCanSeek, nullptr, nullptr};

} // namespace

struct Decoder {
    int kind = KIND_NONE;
    int fd = -1;
    int channels = 0, rate = 0;
    int64_t totalFrames = 0;
    // Monkey's Audio
    APE::IAPEDecompress *ape = nullptr;
    APE::IAPEIO *apeIO = nullptr;  // not owned by the decompressor
    int apeBits = 16, apeAlign = 4;
    bool apeFloat = false;
    // WavPack
    WavpackContext *wv = nullptr;
    WvStream wvStream;
    int wvBytes = 2;
    bool wvFloat = false, wvDsd = false;
    bool wvEnded = false;  // set by a failed seek
    DsdDecimator wvDec;
    // DSF / DFF
    std::unique_ptr<DsdFile> dsd;

    std::vector<uint8_t> bytes;
    std::vector<int32_t> ints;

    ~Decoder() {
        delete ape;
        delete apeIO;
        if (wv) WavpackCloseFile(wv);
        if (fd >= 0) close(fd);
    }
};

namespace {

bool readHead(int fd, uint8_t *buf, size_t len, off_t pos) {
    return pread(fd, buf, len, pos) == (ssize_t) len;
}

/** Detects the format from magic bytes, skipping a leading ID3v2 tag. */
int sniff(int fd) {
    uint8_t h[16];
    off_t pos = 0;
    if (!readHead(fd, h, 10, 0)) return KIND_NONE;
    if (!memcmp(h, "ID3", 3)) {
        pos = 10 + ((h[6] & 0x7f) << 21 | (h[7] & 0x7f) << 14 | (h[8] & 0x7f) << 7 | (h[9] & 0x7f));
        if (h[5] & 0x10) pos += 10;
    }
    if (!readHead(fd, h, 16, pos)) return KIND_NONE;
    if (!memcmp(h, "MAC ", 4) || !memcmp(h, "MACF", 4)) return KIND_APE;
    if (!memcmp(h, "wvpk", 4)) return KIND_WAVPACK;
    if (pos == 0 && !memcmp(h, "DSD ", 4)) return KIND_DSD;
    if (pos == 0 && !memcmp(h, "FRM8", 4) && !memcmp(h + 12, "DSD ", 4)) return KIND_DSD;
    return KIND_NONE;
}

// Blocks that can be decoded. In a file cut off before its last frame starts, the library works that frame's size out
// as negative, asks for gigabytes and crashes. Stop before the first incomplete frame, so it is never reached.
int64_t apePlayableBlocks(Decoder *d, int64_t total) {
    const int64_t last = d->ape->GetInfo(APE::IAPEDecompress::APE_INFO_TOTAL_FRAMES) - 1;
    if (last < 0 || d->ape->GetInfo(APE::IAPEDecompress::APE_INFO_FRAME_BYTES, last) > 0) return total;
    const int64_t size = fileSize(d->fd);
    int64_t n = 0;
    while (n < last - 1 && d->ape->GetInfo(APE::IAPEDecompress::APE_INFO_SEEK_BYTE, n + 1) <= size) n++;
    return std::min<int64_t>(total, n * d->ape->GetInfo(APE::IAPEDecompress::APE_INFO_BLOCKS_PER_FRAME));
}

bool openApe(Decoder *d) {
    d->apeIO = new ApeFdIO(d->fd);
    int err = 0;
    d->ape = CreateIAPEDecompressEx(d->apeIO, &err);
    if (!d->ape || err != 0) return false;
    d->rate = (int) d->ape->GetInfo(APE::IAPEDecompress::APE_INFO_SAMPLE_RATE);
    d->channels = (int) d->ape->GetInfo(APE::IAPEDecompress::APE_INFO_CHANNELS);
    d->apeBits = (int) d->ape->GetInfo(APE::IAPEDecompress::APE_INFO_BITS_PER_SAMPLE);
    d->apeAlign = (int) d->ape->GetInfo(APE::IAPEDecompress::APE_INFO_BLOCK_ALIGN);
    d->apeFloat = (d->ape->GetInfo(APE::IAPEDecompress::APE_INFO_FORMAT_FLAGS) & APE_FORMAT_FLAG_FLOATING_POINT) != 0;
    d->totalFrames = apePlayableBlocks(d, std::max<int64_t>(0, d->ape->GetInfo(APE::IAPEDecompress::APE_DECOMPRESS_TOTAL_BLOCKS)));
    return d->rate > 0 && d->channels > 0 && d->apeAlign > 0;
}

bool openWavPack(Decoder *d) {
    char error[80] = {0};
    d->wvStream = {d->fd, 0};
    d->wv = WavpackOpenFileInputEx64(&wvReader, &d->wvStream, nullptr, error, OPEN_TAGS | OPEN_NORMALIZE | OPEN_DSD_NATIVE, 0);
    if (!d->wv) return false;
    d->channels = WavpackGetNumChannels(d->wv);
    d->wvDsd = (WavpackGetQualifyMode(d->wv) & QMODE_DSD_AUDIO) != 0;
    if (d->wvDsd) {
        int dsdRate = (int) WavpackGetNativeSampleRate(d->wv);
        int decimation = dsdDecimationFor(dsdRate);
        d->wvDec.init(d->channels, dsdRate, decimation);
        d->rate = dsdRate / decimation;
        d->totalFrames = std::max<int64_t>(0, WavpackGetNumSamples64(d->wv) * 8 / decimation);
    } else {
        d->rate = (int) WavpackGetSampleRate(d->wv);
        d->wvBytes = WavpackGetBytesPerSample(d->wv);
        d->wvFloat = (WavpackGetMode(d->wv) & MODE_FLOAT) != 0;
        d->totalFrames = std::max<int64_t>(0, WavpackGetNumSamples64(d->wv));  // -1 when unknown
    }
    return d->rate > 0 && d->channels > 0 && d->channels <= 8;
}

int readApe(Decoder *d, float *out, int maxFrames) {
    const int64_t left = d->totalFrames - d->ape->GetInfo(APE::IAPEDecompress::APE_DECOMPRESS_CURRENT_BLOCK);
    if (left <= 0) return 0;
    maxFrames = (int) std::min<int64_t>(maxFrames, left);
    d->bytes.resize((size_t) maxFrames * d->apeAlign);
    APE::int64 got = 0;
    // A damaged frame returns an error along with silence in its place: keep playing past it.
    d->ape->GetData(d->bytes.data(), maxFrames, &got);
    if (got <= 0) return 0;
    const int n = (int) got * d->channels;
    const uint8_t *p = d->bytes.data();
    const int bps = d->apeAlign / d->channels;
    for (int i = 0; i < n; i++, p += bps) {
        if (d->apeFloat && bps == 4) { float f; memcpy(&f, p, 4); out[i] = f; continue; }
        switch (bps) {
            case 1: out[i] = ((int) p[0] - 128) / 128.f; break;
            case 2: out[i] = (int16_t) (p[0] | p[1] << 8) / 32768.f; break;
            case 3: out[i] = ((int32_t) ((uint32_t) p[0] << 8 | (uint32_t) p[1] << 16 | (uint32_t) p[2] << 24) >> 8) / 8388608.f; break;
            default: out[i] = (int32_t) ((uint32_t) p[0] | (uint32_t) p[1] << 8 | (uint32_t) p[2] << 16 | (uint32_t) p[3] << 24) / 2147483648.f; break;
        }
    }
    return (int) got;
}

int readWavPack(Decoder *d, float *out, int maxFrames) {
    if (!d->wv || d->wvEnded) return 0;
    if (d->wvDsd) {
        int frames = 0;
        const int chunk = 4096;
        d->ints.resize((size_t) chunk * d->channels);
        uint8_t bytes[8];
        while (frames < maxFrames) {
            // Read at most what is needed for the remaining output frames so the cursor stays exact.
            int want = (maxFrames - frames) * d->wvDec.bytesPerOutput();
            if (want > chunk) want = chunk;
            uint32_t got = WavpackUnpackSamples(d->wv, d->ints.data(), (uint32_t) want);
            if (got == 0) break;
            for (uint32_t s = 0; s < got; s++) {
                for (int c = 0; c < d->channels; c++) bytes[c] = (uint8_t) d->ints[(size_t) s * d->channels + c];
                if (d->wvDec.feed(bytes, out + (size_t) frames * d->channels)) frames++;
            }
        }
        return frames;
    }
    d->ints.resize((size_t) maxFrames * d->channels);
    uint32_t got = WavpackUnpackSamples(d->wv, d->ints.data(), (uint32_t) maxFrames);
    const size_t n = (size_t) got * d->channels;
    if (d->wvFloat) {
        memcpy(out, d->ints.data(), n * sizeof(float));
    } else {
        const float scale = 1.f / (float) (1u << (d->wvBytes * 8 - 1));
        for (size_t i = 0; i < n; i++) out[i] = (float) d->ints[i] * scale;
    }
    return (int) got;
}

// After a failed seek libwavpack allows nothing but closing the context: open a fresh one.
bool failWavPackSeek(Decoder *d) {
    WavpackCloseFile(d->wv);
    d->wv = nullptr;
    openWavPack(d);
    d->wvEnded = true;
    return false;
}

bool seekWavPack(Decoder *d, int64_t frame) {
    if (!d->wv || d->totalFrames <= 0) return false;
    d->wvEnded = false;
    frame = std::min(frame, d->totalFrames - 1);  // libwavpack refuses the end position
    if (!d->wvDsd) return WavpackSeekSample64(d->wv, frame) ? true : failWavPackSeek(d);
    int64_t target = frame * d->wvDec.bytesPerOutput();
    int64_t warm = target - d->wvDec.historyBytes();
    if (warm < 0) warm = 0;
    if (!WavpackSeekSample64(d->wv, warm)) return failWavPackSeek(d);
    d->wvDec.reset();
    int64_t left = target - warm;
    d->ints.resize((size_t) 4096 * d->channels);
    uint8_t bytes[8];
    float scratch[8];
    while (left > 0) {
        uint32_t got = WavpackUnpackSamples(d->wv, d->ints.data(), (uint32_t) (left < 4096 ? left : 4096));
        if (got == 0) break;
        for (uint32_t s = 0; s < got; s++) {
            for (int c = 0; c < d->channels; c++) bytes[c] = (uint8_t) d->ints[(size_t) s * d->channels + c];
            d->wvDec.feed(bytes, scratch);
        }
        left -= got;
    }
    d->wvDec.resetPhase();
    return true;
}

std::string apeField(APE::IAPEDecompress *ape, const wchar_t *name) {
    auto *tag = (APE::IAPETag *) ape->GetInfo(APE::IAPEDecompress::APE_INFO_TAG);
    if (!tag) return {};
    char buf[1024];
    int len = sizeof(buf) - 1;
    if (tag->GetFieldString(name, buf, &len, true) != 0) return {};
    buf[len < 0 ? 0 : (len > (int) sizeof(buf) - 1 ? (int) sizeof(buf) - 1 : len)] = 0;
    return buf;
}

std::string wvField(WavpackContext *wv, const char *name) {
    char buf[1024] = {0};
    if (WavpackGetTagItem(wv, name, buf, sizeof(buf)) <= 0) return {};
    return buf;
}

} // namespace

Decoder *decoderOpen(int fd) {
    auto *d = new Decoder();
    d->fd = fd;
    d->kind = sniff(fd);
    bool ok = false;
    switch (d->kind) {
        case KIND_APE: ok = openApe(d); break;
        case KIND_WAVPACK: ok = openWavPack(d); break;
        case KIND_DSD: {
            d->dsd = std::make_unique<DsdFile>();
            ok = d->dsd->open(fd);
            if (ok) { d->channels = d->dsd->channels(); d->rate = d->dsd->outputRate(); d->totalFrames = d->dsd->totalFrames(); }
            break;
        }
        default: break;
    }
    if (!ok) { delete d; return nullptr; }
    return d;
}

DecoderInfo decoderInfo(const Decoder *d) { return {d->rate, d->channels, d->totalFrames, d->kind}; }

int decoderRead(Decoder *d, float *out, int maxFrames) {
    switch (d->kind) {
        case KIND_APE: return readApe(d, out, maxFrames);
        case KIND_WAVPACK: return readWavPack(d, out, maxFrames);
        case KIND_DSD: return d->dsd->read(out, maxFrames);
        default: return -1;
    }
}

bool decoderSeek(Decoder *d, int64_t frame) {
    switch (d->kind) {
        case KIND_APE: return d->totalFrames > 0 && d->ape->Seek(std::min(frame, d->totalFrames - 1)) == 0;
        case KIND_WAVPACK: return seekWavPack(d, frame);
        case KIND_DSD: return d->dsd->seek(frame);
        default: return false;
    }
}

std::vector<std::string> decoderTags(Decoder *d) {
    static const char *keys[] = {"Title", "Artist", "Album", "Album Artist", "Genre", "Year", "Track", "Disc"};
    static const wchar_t *wkeys[] = {L"Title", L"Artist", L"Album", L"Album Artist", L"Genre", L"Year", L"Track", L"Disc"};
    std::vector<std::string> out;
    for (int i = 0; i < 8; i++) {
        if (d->kind == KIND_APE) out.push_back(apeField(d->ape, wkeys[i]));
        else if (d->kind == KIND_WAVPACK && d->wv) out.push_back(wvField(d->wv, keys[i]));
        else out.emplace_back();
    }
    return out;
}

void decoderClose(Decoder *d) { delete d; }

