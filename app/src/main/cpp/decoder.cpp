// The "custom decoder": Monkey's Audio (.ape), WavPack (.wv, including WavPack DSD)
// and DSD (.dsf / .dff). Every format is decoded to interleaved 32-bit float PCM.

#include <unistd.h>
#include <cstdio>
#include <cstring>
#include <memory>
#include <string>
#include <vector>

#include "All.h"
#include "MACLib.h"
#include "IAPETag.h"
#include "StdLibFileIO.h"
#include "wavpack.h"
#include "dsd.h"

#include "decoder.h"

namespace {

enum Kind { KIND_NONE = 0, KIND_APE = 1, KIND_WAVPACK = 2, KIND_DSD = 3 };

} // namespace

struct Decoder {
    int kind = KIND_NONE;
    int fd = -1;
    int channels = 0, rate = 0;
    int64_t totalFrames = 0;
    // Monkey's Audio
    APE::IAPEDecompress *ape = nullptr;
    APE::CStdLibFileIO *apeIO = nullptr;  // not owned by the decompressor
    int apeBits = 16, apeAlign = 4;
    bool apeFloat = false;
    // WavPack
    WavpackContext *wv = nullptr;
    int wvBytes = 2;
    bool wvFloat = false, wvDsd = false;
    int64_t wvDsdCursor = 0;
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

std::string fdPath(int fd) { return "/proc/self/fd/" + std::to_string(fd); }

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

bool openApe(Decoder *d) {
    std::string path = fdPath(d->fd);
    std::wstring wpath(path.begin(), path.end());
    // Opened through an IO object: CreateIAPEDecompress() insists on a .ape file name.
    d->apeIO = new APE::CStdLibFileIO();
    if (d->apeIO->Open(wpath.c_str(), true) != 0) return false;
    int err = 0;
    d->ape = CreateIAPEDecompressEx(d->apeIO, &err);
    if (!d->ape || err != 0) return false;
    d->rate = (int) d->ape->GetInfo(APE::IAPEDecompress::APE_INFO_SAMPLE_RATE);
    d->channels = (int) d->ape->GetInfo(APE::IAPEDecompress::APE_INFO_CHANNELS);
    d->apeBits = (int) d->ape->GetInfo(APE::IAPEDecompress::APE_INFO_BITS_PER_SAMPLE);
    d->apeAlign = (int) d->ape->GetInfo(APE::IAPEDecompress::APE_INFO_BLOCK_ALIGN);
    d->apeFloat = (d->ape->GetInfo(APE::IAPEDecompress::APE_INFO_FORMAT_FLAGS) & APE_FORMAT_FLAG_FLOATING_POINT) != 0;
    d->totalFrames = d->ape->GetInfo(APE::IAPEDecompress::APE_DECOMPRESS_TOTAL_BLOCKS);
    return d->rate > 0 && d->channels > 0 && d->apeAlign > 0;
}

bool openWavPack(Decoder *d) {
    char error[80] = {0};
    d->wv = WavpackOpenFileInput(fdPath(d->fd).c_str(), error, OPEN_WVC | OPEN_TAGS | OPEN_NORMALIZE | OPEN_DSD_NATIVE, 0);
    if (!d->wv) return false;
    d->channels = WavpackGetNumChannels(d->wv);
    d->wvDsd = (WavpackGetQualifyMode(d->wv) & QMODE_DSD_AUDIO) != 0;
    if (d->wvDsd) {
        int dsdRate = (int) WavpackGetNativeSampleRate(d->wv);
        int decimation = dsdDecimationFor(dsdRate);
        d->wvDec.init(d->channels, dsdRate, decimation);
        d->rate = dsdRate / decimation;
        d->totalFrames = WavpackGetNumSamples64(d->wv) * 8 / decimation;
    } else {
        d->rate = (int) WavpackGetSampleRate(d->wv);
        d->wvBytes = WavpackGetBytesPerSample(d->wv);
        d->wvFloat = (WavpackGetMode(d->wv) & MODE_FLOAT) != 0;
        d->totalFrames = WavpackGetNumSamples64(d->wv);
    }
    return d->rate > 0 && d->channels > 0 && d->channels <= 8;
}

int readApe(Decoder *d, float *out, int maxFrames) {
    d->bytes.resize((size_t) maxFrames * d->apeAlign);
    APE::int64 got = 0;
    if (d->ape->GetData(d->bytes.data(), maxFrames, &got) != 0 || got <= 0) return 0;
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
            d->wvDsdCursor += got;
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

bool seekWavPack(Decoder *d, int64_t frame) {
    if (!d->wvDsd) return WavpackSeekSample64(d->wv, frame) != 0;
    int64_t target = frame * d->wvDec.bytesPerOutput();
    int64_t warm = target - d->wvDec.historyBytes();
    if (warm < 0) warm = 0;
    if (!WavpackSeekSample64(d->wv, warm)) return false;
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
    d->wvDsdCursor = target;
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
        case KIND_APE: return d->ape->Seek(frame) == 0;
        case KIND_WAVPACK: return seekWavPack(d, frame);
        case KIND_DSD: return d->dsd->seek(frame);
        default: return false;
    }
}

std::vector<std::string> decoderTags(Decoder *d) {
    static const char *keys[] = {"Title", "Artist", "Album", "Album Artist", "Genre", "Year", "Track"};
    static const wchar_t *wkeys[] = {L"Title", L"Artist", L"Album", L"Album Artist", L"Genre", L"Year", L"Track"};
    std::vector<std::string> out;
    for (int i = 0; i < 7; i++) {
        if (d->kind == KIND_APE) out.push_back(apeField(d->ape, wkeys[i]));
        else if (d->kind == KIND_WAVPACK) out.push_back(wvField(d->wv, keys[i]));
        else out.emplace_back();
    }
    return out;
}

void decoderClose(Decoder *d) { delete d; }

