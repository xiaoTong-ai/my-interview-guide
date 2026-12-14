"""Prepare QuickTalk assets without replacing an operator's dynamic templates."""
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys


def run(*args):
    return subprocess.run(args, check=True, capture_output=True, text=True).stdout


def prepare(source_root, target_root):
    fps = int(os.environ.get("OPENTALKING_QUICKTALK_FPS", "15"))
    edge = int(os.environ.get("OPENTALKING_QUICKTALK_MAX_LONG_EDGE", "512"))
    if not 10 <= fps <= 30 or not 256 <= edge <= 1024:
        raise ValueError("FPS must be 10..30 and max long edge 256..1024")
    for character in ("nova", "atlas"):
        source = source_root / ("interview-" + character)
        target = target_root / source.name
        target.mkdir(parents=True, exist_ok=True)
        template = target / "template.mp4"
        supplied = os.environ.get("INTERVIEW_AVATAR_" + character.upper() + "_VIDEO")
        if supplied:
            clip = Path(supplied).expanduser().resolve(strict=True)
            with clip.open("rb") as stream:
                digest = hashlib.file_digest(stream, "sha256").hexdigest() + f":{fps}:{edge}"
            stamp = target / "template.sha256"
            if not template.exists() or not stamp.exists() or stamp.read_text() != digest:
                temporary = target / "template.pending.mp4"
                run("ffmpeg", "-nostdin", "-hide_banner", "-loglevel", "error", "-y",
                    "-i", str(clip), "-t", "20", "-an", "-vf",
                    f"scale={edge}:{edge}:force_original_aspect_ratio=decrease:force_divisible_by=2,fps={fps}",
                    "-c:v", "libx264", "-pix_fmt", "yuv420p", str(temporary))
                temporary.replace(template)
                stamp.write_text(digest)
            run("ffmpeg", "-nostdin", "-hide_banner", "-loglevel", "error", "-y",
                "-i", str(template), "-frames:v", "1", str(target / "reference.png"))
        elif not template.exists():
            shutil.copy2(source / "reference.png", target / "reference.png")
            run("ffmpeg", "-nostdin", "-hide_banner", "-loglevel", "error", "-y",
                "-loop", "1", "-i", str(target / "reference.png"), "-t", "2", "-r", str(fps),
                "-vf", f"scale={edge}:{edge}", "-c:v", "libx264", "-pix_fmt", "yuv420p", str(template))
            print(f"{character}: photo template; configure INTERVIEW_AVATAR_{character.upper()}_VIDEO for natural motion")
        if not (target / "reference.png").exists():
            run("ffmpeg", "-nostdin", "-hide_banner", "-loglevel", "error", "-y",
                "-i", str(template), "-frames:v", "1", str(target / "reference.png"))
        # Never overwrite an existing custom template merely because the bundled portrait changed.
        stream = json.loads(run("ffprobe", "-v", "error", "-select_streams", "v:0",
            "-show_entries", "stream=width,height,avg_frame_rate", "-of", "json", str(template)))["streams"][0]
        manifest = json.loads((source / "manifest.json").read_text())
        rate = stream.get("avg_frame_rate", str(fps)).split("/")
        actual_fps = round(float(rate[0]) / float(rate[1])) if len(rate) == 2 and float(rate[1]) else fps
        manifest.update(width=stream["width"], height=stream["height"], fps=actual_fps)
        manifest["metadata"]["source_video"] = "template.mp4"
        (target / "manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    prepare(Path(sys.argv[1]), Path(sys.argv[2]))
