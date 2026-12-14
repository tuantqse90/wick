# Speaks the walkthrough's narration with Kokoro, a small neural voice that runs on this machine.
#   uv run --python 3.12 --with kokoro-onnx --with soundfile scripts/tts.py lines.json
# lines.json: {"voice": "af_heart", "speed": 1.0, "dir": "<folder>", "lines": [{"id": "vision", "text": "..."}]}
# Writes <dir>/<id>.wav per line. The model (about 340 MB) is downloaded once into .cache/tts/.
import json, os, sys, urllib.request

HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CACHE = os.path.join(HERE, ".cache", "tts")
BASE = "https://github.com/thewh1teagle/kokoro-onnx/releases/download/model-files-v1.0/"
FILES = ["kokoro-v1.0.onnx", "voices-v1.0.bin"]


def model():
    os.makedirs(CACHE, exist_ok=True)
    for name in FILES:
        dest = os.path.join(CACHE, name)
        if not os.path.exists(dest):
            print(f"  downloading {name}", file=sys.stderr)
            urllib.request.urlretrieve(BASE + name, dest + ".part")
            os.replace(dest + ".part", dest)
    return [os.path.join(CACHE, n) for n in FILES]


def main():
    spec = json.load(open(sys.argv[1]))
    import soundfile as sf
    from kokoro_onnx import Kokoro

    kokoro = Kokoro(*model())
    os.makedirs(spec["dir"], exist_ok=True)
    for line in spec["lines"]:
        samples, rate = kokoro.create(line["text"], voice=spec.get("voice", "af_heart"), speed=spec.get("speed", 1.0), lang="en-us")
        sf.write(os.path.join(spec["dir"], line["id"] + ".wav"), samples, rate)
        print(f"  {line['id']}: {len(samples) / rate:.1f}s", file=sys.stderr)


main()
