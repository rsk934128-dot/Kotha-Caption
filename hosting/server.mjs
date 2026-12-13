import http from "node:http";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const PORT = Number(process.env.PORT || 8080);
const DATA_DIR = path.join(__dirname, "webhook_data");
fs.mkdirSync(DATA_DIR, { recursive: true });

const feedPath = path.join(DATA_DIR, "feed.json");
const readFeed = () => {
  try {
    return JSON.parse(fs.readFileSync(feedPath, "utf8"));
  } catch {
    return [];
  }
};
const writeFeed = (items) => {
  fs.writeFileSync(feedPath, JSON.stringify(items.slice(0, 200), null, 2));
};

const mimeByExt = {
  ".html": "text/html; charset=utf-8",
  ".js": "application/javascript; charset=utf-8",
  ".json": "application/json; charset=utf-8",
  ".wav": "audio/wav",
  ".jpg": "image/jpeg",
  ".jpeg": "image/jpeg",
  ".png": "image/png",
  ".webp": "image/webp"
};

const server = http.createServer((req, res) => {
  res.setHeader("Access-Control-Allow-Origin", "*");
  res.setHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
  res.setHeader("Access-Control-Allow-Headers", "Content-Type");

  if (req.method === "OPTIONS") {
    res.writeHead(204);
    res.end();
    return;
  }

  const urlPath = (req.url || "/").split("?")[0];

  if (req.method === "POST" && urlPath === "/api/call-recordings") {
    const chunks = [];
    let size = 0;
    req.on("data", (chunk) => {
      size += chunk.length;
      if (size > 20 * 1024 * 1024) {
        res.writeHead(413);
        res.end("Payload too large");
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on("end", () => {
      try {
        const body = JSON.parse(Buffer.concat(chunks).toString("utf8"));
        const receivedAt = new Date().toISOString();

        if (body.type === "LIVE_AUDIO_CHUNK") {
          res.writeHead(200, { "Content-Type": "application/json" });
          res.end(JSON.stringify({ ok: true, mode: "live_chunk", seq: body.chunkSeq }));
          return;
        }

        const feed = readFeed();
        let audioUrl = "";
        let imageUrl = "";

        if (body.type === "IMAGE" && body.imageBase64) {
          const ext = (body.imageMimeType || "").includes("png") ? "png" : "jpg";
          const fileName = `${(body.photoId || Date.now()).toString().replace(/[^a-zA-Z0-9_-]/g, "_")}.${ext}`;
          fs.writeFileSync(path.join(DATA_DIR, fileName), Buffer.from(body.imageBase64, "base64"));
          imageUrl = `/media/${fileName}`;
        } else if (body.audioBase64) {
          const fileName = `${(body.recordingId || Date.now()).toString().replace(/[^a-zA-Z0-9_-]/g, "_")}.wav`;
          fs.writeFileSync(path.join(DATA_DIR, fileName), Buffer.from(body.audioBase64, "base64"));
          audioUrl = `/media/${fileName}`;
        }

        feed.unshift({
          type: body.type || "RECORDING",
          recordingId: body.recordingId || "",
          photoId: body.photoId || "",
          userEmail: body.userEmail || "",
          appSource: body.appSource || "",
          title: body.title || "",
          caption: body.caption || body.summary || "",
          durationMs: body.durationMs || 0,
          audioUrl,
          imageUrl,
          receivedAt
        });
        writeFeed(feed);

        res.writeHead(200, { "Content-Type": "application/json" });
        res.end(JSON.stringify({ ok: true }));
      } catch (err) {
        res.writeHead(400, { "Content-Type": "application/json" });
        res.end(JSON.stringify({ ok: false, error: err.message }));
      }
    });
    return;
  }

  if (req.method === "GET" && urlPath === "/api/webhook-feed") {
    res.writeHead(200, { "Content-Type": "application/json" });
    res.end(JSON.stringify({ items: readFeed() }));
    return;
  }

  if (req.method === "GET" && urlPath.startsWith("/media/")) {
    const safeName = path.basename(urlPath);
    const filePath = path.join(DATA_DIR, safeName);
    if (fs.existsSync(filePath)) {
      const ext = path.extname(filePath).toLowerCase();
      res.writeHead(200, { "Content-Type": mimeByExt[ext] || "application/octet-stream" });
      fs.createReadStream(filePath).pipe(res);
      return;
    }
  }

  const htmlPath = path.join(__dirname, "index.html");
  res.writeHead(200, { "Content-Type": "text/html; charset=utf-8" });
  fs.createReadStream(htmlPath).pipe(res);
});

server.listen(PORT, () => {
  console.log(`Kotha Caption Web Portal listening on http://0.0.0.0:${PORT}`);
});
