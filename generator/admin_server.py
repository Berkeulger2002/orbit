"""Loopback-only candidate generation endpoint for the demo staging server."""

from datetime import date
from hmac import compare_digest
from http.server import BaseHTTPRequestHandler, HTTPServer
import json
import os
from pathlib import Path
import re
import subprocess
import sys
from tempfile import TemporaryDirectory
from urllib.parse import parse_qs, urlsplit


ROOT = Path(__file__).resolve().parents[1]
DAILY_PATH = "/api/admin/levels/generate"
BATTLE_PATH = "/api/admin/battle/levels/generate"
UUID = re.compile(r"[0-9a-f-]{36}\Z")


class Handler(BaseHTTPRequestHandler):
    def reply(self, status, payload):
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_POST(self):
        parsed = urlsplit(self.path)
        if parsed.path not in (DAILY_PATH, BATTLE_PATH):
            self.reply(404, {"message": "Bulunamadı."})
            return
        expected = os.environ.get("ORBIT_ADMIN_TOKEN", "")
        supplied = self.headers.get("X-Orbit-Admin-Token", "")
        if not expected or not compare_digest(expected, supplied):
            self.reply(401, {"message": "Admin token geçersiz."})
            return
        if self.headers.get("Content-Length", "0") != "0":
            self.reply(413, {"message": "İstek gövdesi boş olmalı."})
            return
        if parsed.path == BATTLE_PATH:
            if parsed.query:
                self.reply(400, {"message": "Geçersiz istek."})
                return
            try:
                with TemporaryDirectory(prefix="orbit-battle-candidate-") as directory:
                    result = subprocess.run([
                        sys.executable, "generator/battle.py", "generate", "--seed",
                        str(int.from_bytes(os.urandom(6), "big")), "--count", "1",
                        "--exact-6x6", "--output", directory,
                    ], cwd=ROOT, env=os.environ.copy(), capture_output=True,
                        text=True, timeout=120, check=False)
                    if result.returncode:
                        raise RuntimeError(result.stderr[-1000:])
                    files = sorted(Path(directory).glob("*.json"))
                    if len(files) != 1:
                        raise RuntimeError("Battle generator returned no candidate")
                    self.reply(200, json.loads(files[0].read_text(encoding="utf-8")))
            except (OSError, ValueError, RuntimeError, subprocess.TimeoutExpired) as error:
                self.log_error("Battle generator failed: %s", error)
                self.reply(500, {"message": "Battle adayı üretilemedi. Sunucu kayıtlarını kontrol et."})
            return
        params = parse_qs(parsed.query)
        day = params.get("date", [""])[0]
        variation = params.get("variation", [""])[0]
        excluded = params.get("excludeShapes", ["[]"])[0]
        try:
            date.fromisoformat(day)
            if variation and not UUID.fullmatch(variation):
                raise ValueError("Geçersiz aday varyasyonu.")
            if len(excluded) > 2000 or not isinstance(json.loads(excluded), list):
                raise ValueError("Önceki şekil listesi geçersiz.")
        except (ValueError, TypeError):
            self.reply(400, {"message": "Geçerli bir yayın tarihi ve şekil listesi seç."})
            return

        try:
            with TemporaryDirectory(prefix="orbit-candidates-") as directory:
                result = subprocess.run([
                    sys.executable, "generator/cli.py", "generate", "--from", day,
                    "--days", "1", "--output", directory,
                    "--variation", variation, "--exclude-shapes", excluded,
                ], cwd=ROOT, env=os.environ.copy(), capture_output=True,
                    text=True, timeout=120, check=False)
                if result.returncode:
                    self.log_error("Generator failed: %s", result.stderr[-1000:])
                    self.reply(500, {"message": "Aday üretilemedi. Sunucu kayıtlarını kontrol et."})
                    return
                candidates = [json.loads(path.read_text(encoding="utf-8"))
                              for path in sorted(Path(directory).glob("*.json"))]
                if not candidates:
                    raise RuntimeError("Generator returned no candidates")
                self.reply(200, candidates)
        except (OSError, ValueError, RuntimeError, subprocess.TimeoutExpired) as error:
            self.log_error("Generator failed: %s", error)
            self.reply(500, {"message": "Aday üretilemedi. Sunucu kayıtlarını kontrol et."})

    def do_GET(self):
        self.reply(405, {"message": "POST gerekli."})


if __name__ == "__main__":
    if not os.environ.get("ORBIT_ADMIN_TOKEN") or not os.environ.get("ORBIT_MONGODB_URI"):
        raise SystemExit("ORBIT_ADMIN_TOKEN ve ORBIT_MONGODB_URI gerekli")
    port = int(os.environ.get("ORBIT_GENERATOR_PORT", "8083"))
    HTTPServer(("127.0.0.1", port), Handler).serve_forever()
