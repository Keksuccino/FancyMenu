# Video Player

Plays videos in pure Java, without native libraries. Start with `player/VideoPlayer`.

| | Supported | Not supported |
| --- | --- | --- |
| Container | WebM | MP4 and others |
| Video | AV1 with 8-bit 4:2:0 colors, SDR | Other codecs, 10-bit, 12-bit, 4:2:2, 4:4:4, HDR, transparency |
| Audio | Vorbis, mono or stereo | Other codecs like Opus, surround sound |
| Size | Up to 8.9 million pixels, like 4096x2176 | Larger videos, like 8K |

If a video can't be played, `getErrorMessage()` tells why. If only the audio isn't supported, the video plays without sound. Transparent videos play without transparency.

## Recommended Size

**Stay below 4K, especially in modpacks.** The CPU does all of the decoding, so 4K can be too much for low-end systems. 1080p is the safest choice, 1440p is the
highest recommended size. Lower frame rates and bitrates help too.
