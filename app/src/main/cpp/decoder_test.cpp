// decoder_test <in> <out.f32> [seekSeconds]: prints the stream info and tags, then writes the decoded
// audio as raw interleaved 32-bit float. With seekSeconds it seeks first and decodes 2 seconds.
#include <fcntl.h>
#include <cstdio>
#include <cstdlib>
#include <vector>
#include "decoder.h"

int main(int argc, char **argv) {
    if (argc < 3) { fprintf(stderr, "usage: decoder_test in out.f32 [seekSeconds]\n"); return 2; }
    int fd = open(argv[1], O_RDONLY);
    if (fd < 0) { perror("open"); return 1; }
    Decoder *d = decoderOpen(fd);
    if (!d) { fprintf(stderr, "not a supported file\n"); return 1; }
    DecoderInfo i = decoderInfo(d);
    printf("kind=%d rate=%d channels=%d frames=%lld\n", i.kind, i.sampleRate, i.channels, (long long) i.totalFrames);
    for (const auto &t : decoderTags(d)) printf("tag=%s\n", t.c_str());
    long long limit = -1;
    if (argc > 3) {
        long long frame = (long long) (atof(argv[3]) * i.sampleRate);
        printf("seek=%d\n", decoderSeek(d, frame) ? 1 : 0);
        limit = 2LL * i.sampleRate;
    }
    FILE *out = fopen(argv[2], "wb");
    std::vector<float> buf(4096 * (size_t) i.channels);
    long long total = 0;
    for (;;) {
        int n = decoderRead(d, buf.data(), 4096);
        if (n <= 0) break;
        fwrite(buf.data(), sizeof(float), (size_t) n * i.channels, out);
        total += n;
        if (limit >= 0 && total >= limit) break;
    }
    fclose(out);
    printf("decoded=%lld\n", total);
    decoderClose(d);
    return 0;
}
