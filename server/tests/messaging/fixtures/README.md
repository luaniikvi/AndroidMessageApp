`voice-100ms.aac` is a generated 440 Hz tone, not a recording of a person.
It exercises actual decodable AAC in ADTS rather than only a MIME signature.

Generate it with the locally installed FFmpeg:

```text
ffmpeg -f lavfi -i sine=frequency=440:sample_rate=44100:duration=0.1 -ac 1 -c:a aac -b:a 32k -f adts voice-100ms.aac
```
