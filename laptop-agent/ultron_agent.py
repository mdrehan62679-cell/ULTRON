"""ULTRON laptop agent: lets your own phone run commands on this computer.

Run:  python ultron_agent.py
It prints an address and a token; enter both in ULTRON > V6 Hub > Laptop.

Commands run with YOUR user account. This is not a sandbox. Use it only on your
home Wi-Fi, and close the window (Ctrl+C) when you are not using it.
"""
import hashlib
import hmac
import ipaddress
import json
import os
import secrets
import socket
import subprocess
import sys
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

PORT = int(os.environ.get("ULTRON_PORT", "8765"))
HOME = Path.home() / "ultron_workspace"
TOKEN_FILE = Path.home() / ".ultron_agent_token"
seen_nonces = {}


def load_token():
    if TOKEN_FILE.exists():
        return TOKEN_FILE.read_text().strip()
    token = secrets.token_hex(16)
    TOKEN_FILE.write_text(token)
    try:
        TOKEN_FILE.chmod(0o600)
    except OSError:
        pass
    return token


def sign(token, message):
    return hmac.new(token.encode(), message.encode(), hashlib.sha256).hexdigest()


class Handler(BaseHTTPRequestHandler):
    token = ""

    def refuse(self, code):
        self.send_response(code)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def do_POST(self):
        client = ipaddress.ip_address(self.client_address[0])
        if not (client.is_private or client.is_loopback):
            return self.refuse(403)
        length = int(self.headers.get("Content-Length", "0"))
        if self.path != "/run" or not 0 < length <= 20000:
            return self.refuse(404)
        body = self.rfile.read(length).decode("utf-8", "replace")
        stamp = self.headers.get("X-Ultron-Time", "")
        nonce = self.headers.get("X-Ultron-Nonce", "")
        given = self.headers.get("X-Ultron-Sign", "")
        expected = sign(self.token, f"{stamp}\n{nonce}\n{body}")
        if not hmac.compare_digest(given.encode(), expected.encode()):
            return self.refuse(401)
        now = time.time()
        for old, seen_at in list(seen_nonces.items()):
            if now - seen_at > 300:
                del seen_nonces[old]
        if not stamp.isdigit() or abs(now - int(stamp)) > 120 or nonce in seen_nonces:
            return self.refuse(401)
        seen_nonces[nonce] = now

        command = json.loads(body)["cmd"]
        print(f"[{time.strftime('%H:%M:%S')}] running: {command}")
        try:
            done = subprocess.run(command, shell=True, cwd=HOME, capture_output=True, timeout=120)
            code = done.returncode
            output = (done.stdout + done.stderr).decode("utf-8", "replace")
        except subprocess.TimeoutExpired:
            code, output = -1, "Stopped after 120 seconds."
        reply = json.dumps({"exit": code, "output": output[-4000:]})
        data = reply.encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.send_header("X-Ultron-Sign", sign(self.token, f"{nonce}\n{reply}"))
        self.end_headers()
        self.wfile.write(data)

    def log_message(self, *args):
        pass


def lan_address():
    probe = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        probe.connect(("10.255.255.255", 1))
        return probe.getsockname()[0]
    except OSError:
        return "127.0.0.1"
    finally:
        probe.close()


if __name__ == "__main__":
    HOME.mkdir(exist_ok=True)
    Handler.token = load_token()
    print(f"Address: http://{lan_address()}:{PORT}")
    print(f"Token:   {Handler.token}")
    print(f"Commands start in: {HOME}")
    sys.stdout.flush()
    ThreadingHTTPServer(("0.0.0.0", PORT), Handler).serve_forever()
