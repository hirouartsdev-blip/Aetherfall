"""Small local MCP HTTP client; never changes the scene unless the caller requests a tool mutation."""
import argparse
import base64
import json
from pathlib import Path
import urllib.request


class BlockbenchMCP:
    def __init__(self, endpoint="http://127.0.0.1:3000/bb-mcp"):
        self.endpoint = endpoint
        self.opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
        self.headers = {"Content-Type": "application/json", "Accept": "application/json, text/event-stream"}
        self.sequence = 0
        init = self.request("initialize", {
            "protocolVersion": "2025-03-26", "capabilities": {},
            "clientInfo": {"name": "arcanum-blockbench-authoring", "version": "1"},
        })
        self.server_info = init.get("serverInfo", {})
        self.headers["MCP-Protocol-Version"] = init.get("protocolVersion", "2025-03-26")
        self.request("notifications/initialized", notification=True)

    def request(self, method, params=None, notification=False):
        payload = {"jsonrpc": "2.0", "method": method}
        if params is not None:
            payload["params"] = params
        if not notification:
            self.sequence += 1
            payload["id"] = self.sequence
        req = urllib.request.Request(self.endpoint, data=json.dumps(payload).encode("utf-8"), headers=self.headers)
        with self.opener.open(req, timeout=30) as response:
            session = response.headers.get("mcp-session-id")
            if session:
                self.headers["mcp-session-id"] = session
            raw = response.read().decode("utf-8")
        if notification or not raw.strip():
            return None
        if raw.lstrip().startswith("{"):
            message = json.loads(raw)
        else:
            messages = [json.loads(line[5:].strip()) for line in raw.splitlines() if line.startswith("data:")]
            message = next((item for item in messages if item.get("id") == payload["id"]), None)
        if message is None:
            raise RuntimeError("MCP response did not include the request ID")
        if "error" in message:
            raise RuntimeError(json.dumps(message["error"], ensure_ascii=False))
        return message.get("result")

    def call(self, name, arguments=None):
        return self.request("tools/call", {"name": name, "arguments": arguments or {}})


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("method", choices=["tools/list", "tools/call", "resources/list", "resources/read", "prompts/list"])
    parser.add_argument("--params-file", type=Path)
    parser.add_argument("--output", type=Path)
    parser.add_argument("--image-dir", type=Path)
    args = parser.parse_args()
    params = json.loads(args.params_file.read_text(encoding="utf-8-sig")) if args.params_file else {}
    client = BlockbenchMCP()
    result = client.request(args.method, params)
    if args.image_dir and isinstance(result, dict):
        args.image_dir.mkdir(parents=True, exist_ok=True)
        for index, item in enumerate(result.get("content", [])):
            if item.get("type") == "image" and "data" in item:
                extension = {"image/png": ".png", "image/jpeg": ".jpg", "image/webp": ".webp"}.get(item.get("mimeType"), ".img")
                path = args.image_dir / ("mcp-image-" + str(index) + extension)
                path.write_bytes(base64.b64decode(item.pop("data")))
                item["savedPath"] = str(path.resolve())
    if args.output:
        args.output.write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")
    count = len(result.get("tools", [])) if isinstance(result, dict) and "tools" in result else None
    images = [item.get("savedPath") for item in result.get("content", []) if item.get("savedPath")] if isinstance(result, dict) else []
    print(json.dumps({"server": client.server_info, "method": args.method, "toolCount": count,
                      "isError": result.get("isError", False) if isinstance(result, dict) else False,
                      "output": str(args.output) if args.output else None, "images": images}, ensure_ascii=True))


if __name__ == "__main__":
    main()
