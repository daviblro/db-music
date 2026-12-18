// DSD (1-bit) to PCM conversion and DSF / DSDIFF file reading.
#pragma once

#include <cstdint>
#include <vector>

/**
 * Low-pass FIR decimator for 1-bit DSD. Input bytes are MSB-first (the earliest bit is the
 * most significant). Every `decimation / 8` input bytes per channel produce one float sample.
 * The filter is a Blackman-windowed sinc evaluated through per-byte lookup tables, so each
 * output sample costs one table read per filter byte.
 */
class DsdDecimator {
public:
    /** decimation in bits (a multiple of 8, e.g. 32 for DSD64 -> 88.2 kHz). */
    void init(int channels, int dsdRate, int decimation);
    void reset();
    void resetPhase() { count_ = 0; }
    /** Feeds one byte per channel. Returns true and fills out[channels] when an output frame is ready. */
    bool feed(const uint8_t *bytes, float *out);
    int bytesPerOutput() const { return step_; }
    int historyBytes() const { return nb_; }

private:
    int channels_ = 0, nb_ = 0, step_ = 0, pos_ = 0, count_ = 0;
    std::vector<float> table_;                 // nb_ * 256
    std::vector<std::vector<uint8_t>> hist_;   // per channel, 2 * nb_ (written twice for a linear window)
};

/** Picks the decimation (in bits) that brings a DSD rate down to 88.2 kHz or 96 kHz. */
int dsdDecimationFor(int dsdRate);

/** Reads DSF and DSDIFF (DFF, uncompressed only) files from a file descriptor and outputs float PCM. */
class DsdFile {
public:
    /** Returns false if the file is not a supported DSD file. Does not take ownership of fd. */
    bool open(int fd);
    int channels() const { return channels_; }
    int outputRate() const { return dsdRate_ / decimation_; }
    int64_t totalFrames() const { return bytesPerChannel_ * 8 / decimation_; }
    /** Writes up to maxFrames interleaved float frames. Returns the number written (0 at the end). */
    int read(float *out, int maxFrames);
    bool seek(int64_t frame);

private:
    bool openDsf();
    bool openDff();
    bool loadGroup(int64_t group);
    uint8_t byteAt(int channel, int offset) const;

    int fd_ = -1;
    bool dsf_ = false, lsbFirst_ = false;
    int channels_ = 0, dsdRate_ = 0, decimation_ = 32, groupBytes_ = 4096;
    int64_t dataStart_ = 0, bytesPerChannel_ = 0, cursor_ = 0, loadedGroup_ = -1;
    std::vector<uint8_t> group_;
    DsdDecimator dec_;
};
