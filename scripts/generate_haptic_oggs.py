#!/usr/bin/env python3
"""
Generates 7 Android Audio-Coupled Haptic OGG Vorbis assets (ANDROID_HAPTIC=1)
in android-app/app/src/main/assets/haptics/:
  - Codec: Ogg Vorbis, 2 channels (CHANNEL_OUT_MONO | CHANNEL_OUT_HAPTIC_A) @ 48 kHz, 500 ms
  - Uncoupled channels (OV_ECTL_COUPLING_SET = 0) so ZERO cross-talk leaks into Ch 0 speaker!
      Ch 0 (Mono audio): digital silence (0.0)
      Ch 1 (Haptic A):   pure 110 Hz sine wave with 15 ms raised-cosine ramp
  - Vorbis comment: ANDROID_HAPTIC=1
  - 7 amplitude levels aligned with SWEEP_AMPS [20, 45, 80, 120, 165, 210, 255]
"""

import os
import subprocess
import tempfile

C_SRC = r"""
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <ogg/ogg.h>
#include <vorbis/vorbisenc.h>

#define SAMPLE_RATE 48000
#define CHANNELS 2
#define DURATION_S 0.500
#define FREQ_HZ 110.0
#define RAMP_S 0.015

static int encode_ogg(const char *path, double gain) {
    FILE *out = fopen(path, "wb");
    if (!out) { perror("fopen"); return 1; }

    ogg_stream_state os;
    ogg_page og;
    ogg_packet op;
    vorbis_info vi;
    vorbis_comment vc;
    vorbis_dsp_state vd;
    vorbis_block vb;

    vorbis_info_init(&vi);
    if (vorbis_encode_setup_vbr(&vi, CHANNELS, SAMPLE_RATE, 0.5f) != 0) {
        fprintf(stderr, "vorbis_encode_setup_vbr failed\n");
        fclose(out);
        return 1;
    }
    int coupling = 0;
    vorbis_encode_ctl(&vi, OV_ECTL_COUPLING_SET, &coupling);
    if (vorbis_encode_setup_init(&vi) != 0) {
        fprintf(stderr, "vorbis_encode_setup_init failed\n");
        fclose(out);
        return 1;
    }

    vorbis_comment_init(&vc);
    vorbis_comment_add_tag(&vc, "ENCODER", "SparshHapticGen");
    vorbis_comment_add_tag(&vc, "ANDROID_HAPTIC", "1");

    vorbis_analysis_init(&vd, &vi);
    vorbis_block_init(&vd, &vb);
    ogg_stream_init(&os, 0x53504152);

    ogg_packet header, header_comm, header_code;
    vorbis_analysis_headerout(&vd, &vc, &header, &header_comm, &header_code);
    ogg_stream_packetin(&os, &header);
    ogg_stream_packetin(&os, &header_comm);
    ogg_stream_packetin(&os, &header_code);

    while (ogg_stream_flush(&os, &og)) {
        fwrite(og.header, 1, og.header_len, out);
        fwrite(og.body, 1, og.body_len, out);
    }

    const int total = (int)(SAMPLE_RATE * DURATION_S);
    const int ramp = (int)(SAMPLE_RATE * RAMP_S);
    const int block = 1024;
    const double two_pi_f = 2.0 * M_PI * FREQ_HZ;
    int pos = 0;
    int eos = 0;

    while (!eos) {
        int n = total - pos;
        if (n > block) n = block;
        if (n > 0) {
            float **buf = vorbis_analysis_buffer(&vd, n);
            for (int i = 0; i < n; i++) {
                int idx = pos + i;
                double env = 1.0;
                if (idx < ramp) {
                    env = 0.5 * (1.0 - cos(M_PI * idx / ramp));
                } else if (idx >= total - ramp) {
                    int rem = total - 1 - idx;
                    env = 0.5 * (1.0 - cos(M_PI * rem / ramp));
                }
                buf[0][i] = 0.0f; // Silent Mono Audio (Ch 0)
                buf[1][i] = (float)(gain * env * sin(two_pi_f * idx / SAMPLE_RATE)); // Pure 110 Hz Haptic A (Ch 1)
            }
            pos += n;
            vorbis_analysis_wrote(&vd, n);
        } else {
            vorbis_analysis_wrote(&vd, 0);
        }

        while (vorbis_analysis_blockout(&vd, &vb) == 1) {
            vorbis_analysis(&vb, NULL);
            vorbis_bitrate_addblock(&vb);
            while (vorbis_bitrate_flushpacket(&vd, &op)) {
                ogg_stream_packetin(&os, &op);
                while (!eos) {
                    int res = ogg_stream_pageout(&os, &og);
                    if (res == 0) break;
                    fwrite(og.header, 1, og.header_len, out);
                    fwrite(og.body, 1, og.body_len, out);
                    if (ogg_page_eos(&og)) eos = 1;
                }
            }
        }
    }

    ogg_stream_clear(&os);
    vorbis_block_clear(&vb);
    vorbis_dsp_clear(&vd);
    vorbis_comment_clear(&vc);
    vorbis_info_clear(&vi);
    fclose(out);
    return 0;
}

int main(int argc, char **argv) {
    if (argc != 3) {
        fprintf(stderr, "usage: %s <out.ogg> <gain>\n", argv[0]);
        return 2;
    }
    return encode_ogg(argv[1], atof(argv[2]));
}
"""

STEPS = [
    (20, 0.08),
    (45, 0.18),
    (80, 0.31),
    (120, 0.47),
    (165, 0.65),
    (210, 0.82),
    (255, 0.98),
]

OUT_DIR = os.path.join(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
    "android-app",
    "app",
    "src",
    "main",
    "assets",
    "haptics",
)


def main() -> None:
    os.makedirs(OUT_DIR, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        src_path = os.path.join(tmp, "gen.c")
        bin_path = os.path.join(tmp, "gen")
        with open(src_path, "w") as f:
            f.write(C_SRC)
        subprocess.run(
            [
                "clang",
                "-O2",
                "-I/opt/homebrew/include",
                "-L/opt/homebrew/lib",
                src_path,
                "-lvorbisenc",
                "-lvorbis",
                "-logg",
                "-lm",
                "-o",
                bin_path,
            ],
            check=True,
        )
        total_bytes = 0
        for cmd_amp, gain in STEPS:
            ogg_path = os.path.join(OUT_DIR, f"haptic_110hz_a{cmd_amp}.ogg")
            subprocess.run([bin_path, ogg_path, f"{gain:.4f}"], check=True)
            probe = subprocess.check_output(
                [
                    "ffprobe",
                    "-v",
                    "error",
                    "-show_entries",
                    "stream=codec_name,channels,sample_rate:stream_tags=ANDROID_HAPTIC",
                    "-of",
                    "default=nw=1",
                    ogg_path,
                ],
                text=True,
            ).strip()
            sz = os.path.getsize(ogg_path)
            total_bytes += sz
            print(f"{os.path.basename(ogg_path)} ({sz} B): {probe.replace(chr(10), ' | ')}")
        print(f"Total 7 OGG assets size: {total_bytes} bytes")


if __name__ == "__main__":
    main()
