# Suling

**Java media codec adapters built on Foreign Function & Memory (FFM), starting with complete [libFLAC](https://github.com/xiph/flac) bindings — zero JNI.**

[![Java 25](https://img.shields.io/badge/Java-25%2B-blue)](https://openjdk.org/projects/jdk/25/)
[![libFLAC 1.4+](https://img.shields.io/badge/libFLAC-1.4%2B-green)](https://xiph.org/flac/)
[![License: BSD-3-Clause](https://img.shields.io/badge/License-BSD%203--Clause-orange)](LICENSE)

> **Suling** (Sundanese: ᮞᮥᮜ᮪ᮒ᮪) is a traditional bamboo flute from Indonesia. This library brings the beauty of lossless audio to Java through modern FFM APIs.

---

## ✨ Features

- **Zero JNI** — built entirely on the JDK 25 Foreign Function & Memory (FFM) API
- **Full API coverage** — encoder, decoder, and all three metadata levels (0/1/2)
- **Production-quality** — double-close guards, lifecycle validation, structured exceptions
- **Fluent builder API** — `FlacAudioFormat`, `FlacStreamEncoder` chaining
- **Zero-copy PCM views** — `FlacPcmUtils.channelBufferView()` wraps native memory directly
- **Version checking** — `FlacLibraryCheck` for runtime libFLAC detection and diagnostics
- **Codec-neutral audio facade** — `Suling.encode(...)` routes PCM to WAV/FLAC backends
- **Codec-neutral PCM I/O contracts** — `PcmAudioSource` and `PcmAudioSink` unify bounded, ownership-safe adapters
- **Bounded PCM stream flow** — `PcmAudioStreamFlow` connects sources, stateful processing pipelines, and sinks with explicit EOF flushing and ownership; optional `PcmAudioStreamFlowObserver` reports progress, completion, and failure phases
- **Bounded PCM transfer** — `PcmAudioTransfer` copies between source/sink adapters while respecting both chunk limits
- **Bounded in-memory PCM adapters** — `PcmBufferSource` and `PcmBufferSink` bridge caller-owned buffers with explicit capacity and ownership
- **Bounded raw PCM stream I/O** — Java stream adapters bridge raw PCM to owned buffers
- **FFmpeg bridge diagnostics** — optional FFM discovery for libavcodec/libavformat/libavutil, ready for future MP3/Opus/AAC/video backends
- **Typed exceptions** — `FlacInitException`, `FlacEncodingException`, `FlacDecodingException`, `FlacMetadataException`
- **Comprehensive tests** — unit tests (pure Java) + integration tests (requires libFLAC)
- **Sources & Javadoc JARs** — generated at build time

---

## 📋 Requirements

| Requirement | Version |
|---|---|
| JDK | 25+ (FFM API is stable) |
| Maven | 3.9+ |
| libFLAC | 1.4+ (libFLAC.so.12 on Linux) |

### Installing libFLAC

```bash
# Debian / Ubuntu
sudo apt install libflac-dev

# Fedora / RHEL
sudo dnf install flac-devel

# macOS (Homebrew)
brew install flac

# Windows (vcpkg)
vcpkg install flac:x64-windows
```

---

## 🛠️ Build

```bash
# Compile and package (unit tests only, no libFLAC needed)
mvn package

# With integration tests (requires libFLAC installed)
mvn test -Pintegration

# Full build: sources + Javadoc JARs
mvn verify -Pintegration
```

---

## 🚀 Quick Start

### Codec-neutral Audio API

Use the `tech.kayys.suling.audio` facade when callers should not care which
backend writes the final file:

```java
PcmAudio pcm = PcmAudio.fromInterleavedS16(
        pcmBytes,
        2,
        48_000,
        frames,
        Map.of("INAM", "hello"));

EncodedMedia wav = Suling.encode(pcm, AudioEncodeOptions.wav());
EncodedMedia flac = Suling.encode(pcm, AudioEncodeOptions.flac());
EncodedMedia mp3 = Suling.encode(pcm, AudioEncodeOptions.builder()
        .format("mp3")
        .bitrateKbps(192)
        .build());
```

WAV is pure Java. FLAC uses the libFLAC FFM backend. FFmpeg libraries are
discovered through FFM diagnostics; MP3 is backed by FFmpeg/libmp3lame. Opus,
AAC, and video backends are intended to plug into the same facade.

### Qwen-SVG CodeAudio (experimental)

Suling contains a scalar Java decoder for the documented q9 main component.
The SVG parser remains outside Suling: a structured-document parser maps the
validated audio element into `QwenSvgCodeAudio`, keeping Suling independent of
Aljabr and SVG inspection.

```java
var codeAudio = new QwenSvgCodeAudio(
        sampleRate,
        sampleCount,
        transformSize,
        frames,
        bands);

PcmAudio pcm = new QwenSvgCodeAudioDecoder().decodeMainComponent(codeAudio);
```

The decoder currently returns mono F64 little-endian PCM and enforces an
allocation ceiling. It rejects documents containing background bands rather
than silently dropping that component. The paper does not fully specify the
legacy stochastic background generator, so background synthesis and exact
upstream waveform parity are not claimed. The scalar implementation is a
reference baseline, not a real-time optimized decoder.

---

## 1. Check Library Availability (NEW!)

Before using the encoder/decoder, verify that libFLAC is available:

```java
if (!FlacLibraryCheck.isAvailable()) {
    System.err.println("libFLAC not found!");
    System.err.println(FlacLibraryCheck.getDiagnostics());
    return;
}

System.out.println("Using libFLAC version: " + FlacLibraryCheck.getVersion());
```

### 2. Encode PCM to FLAC

```java
var fmt = FlacAudioFormat.builder()
        .channels(2)
        .bitsPerSample(16)
        .sampleRate(44_100)
        .totalSamples(numFrames)
        .build();

try (var enc = new FlacStreamEncoder()) {
    enc.applyFormat(fmt)
       .setCompressionLevel(5)
       .setVerify(true);

    enc.initFile(Path.of("output.flac"), progressCallback);
    enc.processInterleaved(interleavedPcm);
    enc.finish();
}
```

### 3. Decode a FLAC file

```java
try (var dec = new FlacStreamDecoder()) {
    dec.setMd5Checking(true);
    dec.setMetadataRespondAll();

    dec.initFile(Path.of("song.flac"),
        (frame, buffers) -> {
            int[] pcm = FlacPcmUtils.extractInterleavedInt32(frame, buffers);
            // … process audio …
            return StreamDecoderH.WRITE_STATUS_CONTINUE;
        },
        meta -> { /* metadata block */ },
        err  -> System.err.println("Decode error: " + err));

    dec.processUntilEndOfStream();
}
```

### 4. Read stream info (Level 0 — no full decode)

```java
FlacMetadata.StreamInfo info = FlacMetadata.getStreamInfo(Path.of("song.flac"));
System.out.printf("%d Hz / %d-bit / %d ch  (%.1f s)%n",
        info.sampleRate(), info.bitsPerSample(), info.channels(),
        info.durationSeconds());
System.out.println("MD5: " + info.md5Hex());
```

### 5. Encode to an in-memory byte array

```java
byte[] flacData = FlacUsageExamples.exampleEncodeToBytes(
        FlacAudioFormat.CD_QUALITY, interleavedPcm);
```

### 6. Edit Vorbis comment tags (Level 2)

```java
try (var chain = new FlacMetadata.Chain()) {
    chain.read(Path.of("song.flac"));
    try (var it = chain.iterator()) {
        do {
            if (it.getBlockType() == FlacFormat.MetadataType.VORBIS_COMMENT) {
                MemorySegment block = it.getBlock();
            }
        } while (it.next());
    }
    chain.mergePadding();
    chain.write(true, true);
}
```

---

## 🏗️ Architecture Notes

### Two-layer design

Every native API surface is split into two layers:

| Layer | Class | Purpose |
|---|---|---|
| **Raw** | `StreamDecoderH`, `StreamEncoderH`, `MetadataH` | Exact downcall handles; static methods; no lifecycle management |
| **High-level** | `FlacStreamDecoder`, `FlacStreamEncoder`, `FlacMetadata.*` | `AutoCloseable`; functional callbacks; fluent API; exception translation |

Use the raw layer only when you need a function not exposed by the high-level layer.

### Upcall stub lifetime

Each `FlacStreamDecoder` / `FlacStreamEncoder` instance creates a **confined `Arena`**
that owns all upcall stubs for that instance. When the decoder/encoder is closed,
the arena is closed and all stubs are freed atomically.

### Thread safety

No high-level class is thread-safe. Use one decoder/encoder per thread, or add
external synchronisation. The `FlacLibrary` singleton (static initializer) is
thread-safe after class loading.

### `C_BOOL` mapping

`FLAC__bool` is defined in the C headers as `int` (not C99 `_Bool`). The binding
correctly maps it to `ValueLayout.JAVA_INT` (`C_BOOL = JAVA_INT`), not `JAVA_BYTE`.

---

## 📝 Real-World Examples

See the source tree and Javadocs for complete encoder, decoder, metadata,
streaming and conversion examples.

---

## 📚 Changelog

### Qwen-SVG CodeAudio (experimental)

- Added an immutable q9 CodeAudio input model independent of SVG parsing.
- Added scalar main-component synthesis to mono F64 PCM.
- Added strict allocation bounds and explicit rejection of unsupported background bands.
- Added numerical and PCM-contract unit tests.

### 0.1.0

- Complete libFLAC FFM bindings, metadata APIs, PCM adapters and codec-neutral audio facade.
- Structured diagnostics, lifecycle validation, examples and documentation.

---

## ⚖️ Disclaimer

This is an independent implementation and is **not affiliated with or endorsed by**
the [Xiph.Org Foundation](https://xiph.org) or the official FLAC project.
FLAC is a trademark of the Xiph.Org Foundation.

---

## 📄 License

BSD-3-Clause License. See LICENSE for details.
