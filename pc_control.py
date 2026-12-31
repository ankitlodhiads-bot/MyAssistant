"""PC bridge for MyAssistant (Windows). Home Wi-Fi only.

pip install flask
set ASSISTANT_TOKEN=your-long-secret
python pc_control.py
"""
import ctypes
import hmac
import os
import subprocess

from flask import Flask, abort, jsonify, request

TOKEN = os.environ.get("ASSISTANT_TOKEN", "")
if len(TOKEN) < 8:
    raise SystemExit("Set ASSISTANT_TOKEN to at least 8 characters first.")

# Only these can be opened. Add your own.
APPS = {"notepad": "notepad", "calculator": "calc", "chrome": "chrome",
        "explorer": "explorer", "spotify": "spotify:"}
MEDIA = {"playpause": 0xB3, "next": 0xB0, "previous": 0xB1}

app = Flask(__name__)


@app.before_request
def check_token():
    if not hmac.compare_digest(request.headers.get("X-Token", "").encode(), TOKEN.encode()):
        abort(401)


@app.post("/lock")
def lock():
    ctypes.windll.user32.LockWorkStation()
    return jsonify(ok=True)


@app.post("/sleep")
def sleep():
    subprocess.Popen("timeout /t 2 >nul & rundll32.exe powrprof.dll,SetSuspendState 0,1,0", shell=True)
    return jsonify(ok=True)


@app.post("/media/<action>")
def media(action):
    key = MEDIA.get(action) or abort(404)
    ctypes.windll.user32.keybd_event(key, 0, 0, 0)
    ctypes.windll.user32.keybd_event(key, 0, 2, 0)
    return jsonify(ok=True)


@app.post("/open/<name>")
def open_app(name):
    target = APPS.get(name) or abort(404)
    subprocess.Popen(f'start "" "{target}"', shell=True)
    return jsonify(ok=True)


if __name__ == "__main__":
    app.run(host="0.0.0.0", port=5000)
