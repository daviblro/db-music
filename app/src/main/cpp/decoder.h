// Custom decoder API: Monkey's Audio, WavPack and DSD (DSF / DFF) to interleaved float PCM.
#pragma once

#include <cstdint>
#include <string>
#include <vector>

struct Decoder;

struct DecoderInfo {
    int sampleRate;
    int channels;
    int64_t totalFrames;
    int kind;  // 1 = APE, 2 = WavPack, 3 = DSD
};

/** Takes ownership of fd (closed by decoderClose, or here on failure). Returns null for other formats. */
Decoder *decoderOpen(int fd);
DecoderInfo decoderInfo(const Decoder *d);
/** Writes up to maxFrames interleaved frames. Returns frames written, 0 at the end, -1 on error. */
int decoderRead(Decoder *d, float *out, int maxFrames);
bool decoderSeek(Decoder *d, int64_t frame);
/** Title, artist, album, album artist, genre, year, track, disc (UTF-8, empty when missing). */
std::vector<std::string> decoderTags(Decoder *d);
void decoderClose(Decoder *d);
