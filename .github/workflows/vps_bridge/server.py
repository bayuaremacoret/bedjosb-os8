import json
import os
import time
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer

# Ganti path ini sesuai lokasi folder MQL5\Files di terminal MT5 VPS kamu
MQL5_FILES_DIR = r"C:\MT5\MQL5\Files"
PANEL_DIR = r"C:\AutoEntryPanel"
PORT = 8080

STATUS_FILE = os.path.join(MQL5_FILES_DIR, "autoentry_status.json")
CMD_FILE = os.path.join(MQL5_FILES_DIR, "autoentry_cmd.json")


class PanelHandler(SimpleHTTPRequestHandler):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=PANEL_DIR, **kwargs)

    def _send_json(self, code, payload):
        body = json.dumps(payload).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if self.path.startswith("/api/status"):
            pairs_map = {}
            try:
                if os.path.isdir(MQL5_FILES_DIR):
                    for fname in os.listdir(MQL5_FILES_DIR):
                        if fname.startswith("autoentry_status_") and fname.endswith(".json"):
                            fpath = os.path.join(MQL5_FILES_DIR, fname)
                            with open(fpath, "r", encoding="utf-8") as f:
                                item = json.load(f)
                            sym = item.get("pair")
                            if sym:
                                pairs_map[sym] = {
                                    "mode": item.get("mode", "OFF"),
                                    "lot": str(item.get("lot", "0.01")),
                                    "maxOrders": str(item.get("maxOrders", "1")),
                                    "orderStatus": item.get("orderStatus", "0 Open"),
                                    "paused": bool(item.get("paused", False))
                                }
                self._send_json(200, {"pairs": pairs_map})
            except Exception as err:
                self._send_json(500, {"error": str(err)})
            return
    def do_POST(self):
        if self.path == "/api/command":
            try:
                length = int(self.headers.get("Content-Length", 0))
                raw = self.rfile.read(length).decode("utf-8")
                cmd = json.loads(raw)
                cmd["ts"] = int(time.time() * 1000)

                os.makedirs(MQL5_FILES_DIR, exist_ok=True)
                tmp_file = CMD_FILE + ".tmp"
                with open(tmp_file, "w", encoding="utf-8") as f:
                    json.dump(cmd, f, indent=2)
                os.replace(tmp_file, CMD_FILE)

                self._send_json(200, {"ok": True, "command": cmd})
            except Exception as err:
                self._send_json(400, {"ok": False, "error": str(err)})
            return

        self._send_json(404, {"ok": False, "error": "Not found"})

    def log_message(self, format, *args):
        # Kurangi log berlebih agar hemat I/O konsol di VPS
        return


if __name__ == "__main__":
    os.makedirs(PANEL_DIR, exist_ok=True)
    server = ThreadingHTTPServer(("0.0.0.0", PORT), PanelHandler)
    print(f"AutoEntry Bridge running on port {PORT}...")
    server.serve_forever()