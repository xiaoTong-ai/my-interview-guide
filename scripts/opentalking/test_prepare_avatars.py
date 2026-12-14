"""Asset preparation checks; uses temporary files and never touches the runtime."""
import hashlib
import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

from prepare_avatars import prepare


class AvatarAssetTest(unittest.TestCase):
    def test_dynamic_template_is_preserved_and_reference_matches(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            clip = root / "dynamic portrait.mp4"
            subprocess.run(["ffmpeg", "-hide_banner", "-loglevel", "error", "-f", "lavfi",
                "-i", "testsrc2=size=160x240:rate=15", "-t", "1", "-pix_fmt", "yuv420p", str(clip)], check=True)
            target = root / "output"
            env = {"INTERVIEW_AVATAR_NOVA_VIDEO": str(clip), "INTERVIEW_AVATAR_ATLAS_VIDEO": str(clip),
                   "OPENTALKING_QUICKTALK_FPS": "15", "OPENTALKING_QUICKTALK_MAX_LONG_EDGE": "512"}
            with patch.dict(os.environ, env):
                prepare(Path(__file__).parent / "avatars", target)
            template = target / "interview-nova/template.mp4"
            digest = hashlib.sha256(template.read_bytes()).hexdigest()
            data = json.loads((template.parent / "manifest.json").read_text())
            self.assertEqual(data["metadata"]["source_video"], "template.mp4")
            self.assertGreater(data["height"], data["width"])
            self.assertTrue((template.parent / "reference.png").exists())
            with patch.dict(os.environ, {"INTERVIEW_AVATAR_NOVA_VIDEO": "", "INTERVIEW_AVATAR_ATLAS_VIDEO": ""}):
                prepare(Path(__file__).parent / "avatars", target)
            self.assertEqual(hashlib.sha256(template.read_bytes()).hexdigest(), digest)
            frames = subprocess.check_output(["ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries", "stream=nb_frames", "-of", "json", str(template)])
            self.assertGreater(int(json.loads(frames)["streams"][0]["nb_frames"]), 1)


if __name__ == "__main__":
    unittest.main()
