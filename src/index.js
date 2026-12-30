
const json = (data, status = 200, headers = {}) =>
  new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json",
      "Cache-Control": "no-store",
      ...headers
    }
  });

const randomId = () => crypto.randomUUID();

const FEATURES = [
  "ai_image_studio",
  "ai_video_studio",
  "animation_studio",
  "live_avatar",
  "my_projects"
];

const IMAGE_MODEL = "@cf/black-forest-labs/flux-1-schnell";
const DAILY_IMAGE_LIMIT = 10;
const MAGIC_HOUR_API = "https://api.magichour.ai";

const VIDEO_MODEL = "ltx-2.5";
const VIDEO_DURATION = 5;
const VIDEO_RESOLUTION = "480p";

async function reserveVideoRequest(env, userId) {
  await env.DB.prepare(`
    CREATE TABLE IF NOT EXISTS video_generation_limits (
      user_id TEXT PRIMARY KEY,
      last_request_at TEXT NOT NULL
    )
  `).run();

  const result = await env.DB.prepare(`
    INSERT INTO video_generation_limits (user_id, last_request_at)
    VALUES (?, datetime('now'))
    ON CONFLICT(user_id)
    DO UPDATE SET last_request_at = datetime('now')
    WHERE last_request_at <= datetime('now', '-60 seconds')
    RETURNING user_id
  `).bind(userId).first();

  return !!result;
}

async function prepareVideoAssets(env) {
  await env.DB.prepare(`
    CREATE TABLE IF NOT EXISTS video_assets (
      file_path TEXT PRIMARY KEY,
      user_id TEXT NOT NULL,
      created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
    )
  `).run();
}

async function hash(value) {
  const bytes = new TextEncoder().encode(value);
  const digest = await crypto.subtle.digest("SHA-256", bytes);

  return Array.from(new Uint8Array(digest))
    .map(b => b.toString(16).padStart(2, "0"))
    .join("");
}

async function passwordHash(password, salt = crypto.randomUUID()) {
  const key = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(password),
    "PBKDF2",
    false,
    ["deriveBits"]
  );

  const bits = await crypto.subtle.deriveBits({
    name: "PBKDF2",
    salt: new TextEncoder().encode(salt),
    iterations: 100000,
    hash: "SHA-256"
  }, key, 256);

  const result = Array.from(new Uint8Array(bits))
    .map(b => b.toString(16).padStart(2, "0"))
    .join("");

  return `${salt}.${result}`;
}

async function checkPassword(password, stored) {
  const [salt] = (stored || "").split(".");
  if (!salt) return false;

  return (await passwordHash(password, salt)) === stored;
}

async function readBody(request) {
  try {
    return await request.json();
  } catch {
    return null;
  }
}

function cookie(value) {
  return `deeps_session=${value}; HttpOnly; Secure; SameSite=Strict; Path=/; Max-Age=604800`;
}

function getCookie(request) {
  const item = (request.headers.get("Cookie") || "")
    .split(";")
    .map(x => x.trim())
    .find(x => x.startsWith("deeps_session="));

  return item ? item.split("=").slice(1).join("=") : null;
}

async function currentUser(request, env) {
  const sid = getCookie(request);
  if (!sid) return null;

  const session = await env.DB.prepare(
    `SELECT user_id FROM sessions
     WHERE id = ? AND expires_at > datetime('now')`
  ).bind(sid).first();

  if (!session) return null;

  return await env.DB.prepare(
    "SELECT id, username, role, status FROM users WHERE id = ?"
  ).bind(session.user_id).first();
}

async function requireAdmin(request, env) {
  const user = await currentUser(request, env);

  return user && user.role === "admin" && user.status === "active"
    ? user
    : null;
}

async function createSession(user, deviceHash, env) {
  const sid = randomId() + randomId();

  await env.DB.prepare(
    `INSERT INTO sessions
     (id, user_id, device_key_hash, expires_at)
     VALUES (?, ?, ?, datetime('now', '+7 days'))`
  ).bind(sid, user.id, deviceHash).run();

  return sid;
}

async function getPermissions(userId, env) {
  const result = await env.DB.prepare(
    `SELECT id, user_id, feature, enabled
     FROM permissions
     WHERE user_id = ?
     ORDER BY feature`
  ).bind(userId).all();

  return result.results || [];
}

async function canUseFeature(user, feature, env) {
  if (!user || user.status !== "active") return false;
  if (user.role === "admin") return true;

  const permission = await env.DB.prepare(
    `SELECT enabled FROM permissions
     WHERE user_id = ? AND feature = ?`
  ).bind(user.id, feature).first();

  return !!permission && Number(permission.enabled) === 1;
}

async function prepareImageUsage(env) {
  await env.DB.prepare(`
    CREATE TABLE IF NOT EXISTS ai_usage (
      usage_date TEXT PRIMARY KEY,
      image_count INTEGER NOT NULL DEFAULT 0
    )
  `).run();
}

async function reserveImageRequest(env) {
  await prepareImageUsage(env);

  const date = new Date().toISOString().slice(0, 10);

  const reservation = await env.DB.prepare(`
    INSERT INTO ai_usage (usage_date, image_count)
    VALUES (?, 1)
    ON CONFLICT(usage_date)
    DO UPDATE SET image_count = image_count + 1
    WHERE image_count < ?
    RETURNING image_count
  `).bind(date, DAILY_IMAGE_LIMIT).first();

  return {
    allowed: !!reservation,
    used: reservation ? Number(reservation.image_count) : DAILY_IMAGE_LIMIT,
    remaining: reservation
      ? Math.max(0, DAILY_IMAGE_LIMIT - Number(reservation.image_count))
      : 0
  };
}

async function generateImage(request, env, user) {
  if (!(await canUseFeature(user, "ai_image_studio", env))) {
    return json({
      error: "You do not have permission to use AI Image Studio."
    }, 403);
  }

  if (!env.AI || typeof env.AI.run !== "function") {
    return json({
      error: "Cloudflare Workers AI is not connected. Check the AI binding."
    }, 503);
  }

  const body = await readBody(request);

  if (!body || typeof body.prompt !== "string") {
    return json({
      error: "Please enter an image description."
    }, 400);
  }

  const prompt = body.prompt.trim();

  if (!prompt || prompt.length > 1000) {
    return json({
      error: "Your image description must be between 1 and 1000 characters."
    }, 400);
  }

  let usage;

  try {
    usage = await reserveImageRequest(env);
  } catch (error) {
    console.error("IMAGE USAGE ERROR:", error);

    return json({
      error: "Could not check the daily image allowance."
    }, 500);
  }

  if (!usage.allowed) {
    return json({
      error: "OLAKELLY DEEPS has reached its daily limit of 10 images. Please try again after the daily reset.",
      dailyLimit: DAILY_IMAGE_LIMIT,
      remaining: 0
    }, 429);
  }

  try {
    const result = await env.AI.run(IMAGE_MODEL, {
      prompt,
      steps: 4
    });

    if (!result || typeof result.image !== "string" || !result.image) {
      console.error("CLOUDFLARE IMAGE RESULT:", result);

      return json({
        error: "The AI service did not return a usable image."
      }, 502);
    }

    const imageUrl =
      "data:image/jpeg;charset=utf-8;base64," + result.image;

    return json({
      success: true,
      status: "COMPLETED",
      imageUrl,
      prompt,
      model: IMAGE_MODEL,
      usage: {
        dailyLimit: DAILY_IMAGE_LIMIT,
        used: usage.used,
        remaining: usage.remaining
      },
      message: "Your image has been generated successfully."
    });

  } catch (error) {
    console.error("CLOUDFLARE AI IMAGE ERROR:", error);

    const errorText = String(error.message || error);

    if (/429|daily|neuron|quota|limit/i.test(errorText)) {
      return json({
        error: "Cloudflare's free AI allowance or capacity limit has been reached. Please try again later."
      }, 429);
    }

    return json({
      error: "Cloudflare could not generate this image. Please try again."
    }, 502);
  }
}

// Read Magic Hour account balance.
// This does not spend credits.
async function getMagicHourAccount(env) {
  if (!env.MAGIC_HOUR_API_KEY) {
    return json({
      error: "Magic Hour API key is not configured."
    }, 503);
  }

  try {
    const response = await fetch(`${MAGIC_HOUR_API}/v1/account`, {
      method: "GET",
      headers: {
        "Accept": "application/json",
        "Authorization": `Bearer ${env.MAGIC_HOUR_API_KEY}`
      }
    });

    const data = await response.json().catch(() => ({}));

    if (!response.ok) {
      console.error("MAGIC HOUR ACCOUNT ERROR:", response.status);

      return json({
        error: response.status === 401
          ? "Magic Hour rejected the API key. Check the Cloudflare secret."
          : "Could not read the Magic Hour account.",
        providerStatus: response.status
      }, response.status === 401 ? 502 : 503);
    }

    return json({
      success: true,
      provider: "Magic Hour",
      tier: data.tier,
      credits: data.credits,
      autoReload: data.auto_reload?.status || "unknown",
      message: "Magic Hour connection verified. No credits were spent."
    });

  } catch (error) {
    console.error("MAGIC HOUR CONNECTION ERROR:", error);

    return json({
      error: "Could not connect to Magic Hour."
    }, 502);
  }
}

// Estimate image-to-video cost.
// This request does not generate media or spend credits.
async function estimateMagicHourVideo(env) {
  if (!env.MAGIC_HOUR_API_KEY) {
    return json({
      error: "Magic Hour API key is not configured."
    }, 503);
  }

  try {
    const params = new URLSearchParams({
      tool: "image-to-video",
      end_seconds: String(VIDEO_DURATION),
      model: VIDEO_MODEL,
      resolution: VIDEO_RESOLUTION,
      audio: "false"
    });

    const response = await fetch(
      `${MAGIC_HOUR_API}/v1/estimate/video?${params.toString()}`,
      {
        method: "GET",
        headers: {
          "Accept": "application/json",
          "Authorization": `Bearer ${env.MAGIC_HOUR_API_KEY}`
        }
      }
    );

    const data = await response.json().catch(() => ({}));

    if (!response.ok) {
      console.error("MAGIC HOUR ESTIMATE ERROR:", response.status);

      return json({
        error: "Magic Hour could not estimate the video cost.",
        providerStatus: response.status
      }, 502);
    }

    const estimatedCredits =
      data.estimated_credits ??
      data.estimatedCredits ??
      data.credits;

    if (
      estimatedCredits === undefined ||
      estimatedCredits === null ||
      !Number.isFinite(Number(estimatedCredits))
    ) {
      console.error("MAGIC HOUR ESTIMATE RESPONSE:", data);

      return json({
        error: "Magic Hour did not return an estimated credit amount."
      }, 502);
    }

    return json({
      success: true,
      provider: "Magic Hour",
      tool: "image-to-video",
      model: VIDEO_MODEL,
      duration: VIDEO_DURATION,
      resolution: VIDEO_RESOLUTION,
      audio: false,
      estimatedCredits: Number(estimatedCredits),
      creditsWillBeSpent: false,
      message: "This is only a cost estimate. No credits were spent."
    });

  } catch (error) {
    console.error("MAGIC HOUR ESTIMATE CONNECTION ERROR:", error);

    return json({
      error: "Could not connect to Magic Hour to estimate the video cost."
    }, 502);
  }
}

// Upload the user's existing avatar photograph to Magic Hour.
// The signed upload URL and API key are never returned to the browser.
async function uploadMagicHourAvatar(request, env, user) {
  if (!(await canUseFeature(user, "ai_video_studio", env))) {
    return json({
      error: "You do not have permission to use AI Video Studio."
    }, 403);
  }

  if (!env.MAGIC_HOUR_API_KEY) {
    return json({
      error: "Magic Hour API key is not configured."
    }, 503);
  }

  const body = await readBody(request);

  if (!body || typeof body.imageDataUrl !== "string") {
    return json({
      error: "Your saved avatar photograph is required."
    }, 400);
  }

  const match = body.imageDataUrl.match(
    /^data:(image\/(?:jpeg|png|webp));base64,([A-Za-z0-9+/]+={0,2})$/
  );

  if (!match) {
    return json({
      error: "Please provide a valid JPEG, PNG or WebP photograph."
    }, 400);
  }

  const mimeType = match[1];
  const base64 = match[2];

  if (
    base64.length > 11200000 ||
    base64.length % 4 !== 0
  ) {
    return json({
      error: "Your avatar photograph is too large or invalid. Maximum size is 8 MB."
    }, 413);
  }

  let bytes;

  try {
    const binary = atob(base64);

    if (binary.length === 0 || binary.length > 8 * 1024 * 1024) {
      return json({
        error: "Your avatar photograph must be smaller than 8 MB."
      }, 413);
    }

    bytes = new Uint8Array(binary.length);

    for (let i = 0; i < binary.length; i++) {
      bytes[i] = binary.charCodeAt(i);
    }
  } catch {
    return json({
      error: "The avatar photograph could not be decoded."
    }, 400);
  }

  const extension = {
    "image/jpeg": "jpg",
    "image/png": "png",
    "image/webp": "webp"
  }[mimeType];

  try {
    const uploadResponse = await fetch(
      `${MAGIC_HOUR_API}/v1/files/upload-urls`,
      {
        method: "POST",
        headers: {
          "Accept": "application/json",
          "Content-Type": "application/json",
          "Authorization": `Bearer ${env.MAGIC_HOUR_API_KEY}`
        },
        body: JSON.stringify({
          items: [{
            type: "image",
            extension
          }]
        })
      }
    );

    const uploadData = await uploadResponse.json().catch(() => ({}));

    if (!uploadResponse.ok) {
      console.error(
        "MAGIC HOUR UPLOAD URL ERROR:",
        uploadResponse.status
      );

      return json({
        error: "Magic Hour could not prepare the avatar upload.",
        providerStatus: uploadResponse.status
      }, 502);
    }

    const item = Array.isArray(uploadData.items)
      ? uploadData.items[0]
      : null;

    const uploadUrl = item?.upload_url;
    const filePath = item?.file_path;

    if (
      typeof uploadUrl !== "string" ||
      typeof filePath !== "string" ||
      !/^api-assets\/[A-Za-z0-9._/-]+$/.test(filePath) ||
      filePath.split("/").includes("..")
    ) {
      console.error("MAGIC HOUR UPLOAD RESPONSE INVALID");

      return json({
        error: "Magic Hour returned an invalid upload destination."
      }, 502);
    }

    const signedUrl = new URL(uploadUrl);

    if (signedUrl.protocol !== "https:") {
      return json({
        error: "Magic Hour returned an insecure upload destination."
      }, 502);
    }

    const putResponse = await fetch(signedUrl.toString(), {
      method: "PUT",
      headers: {
        "Content-Type": mimeType
      },
      body: bytes
    });

    if (!putResponse.ok) {
      console.error("MAGIC HOUR PHOTO PUT ERROR:", putResponse.status);

      return json({
        error: "The avatar photograph could not be uploaded.",
        providerStatus: putResponse.status
      }, 502);
    }

    await prepareVideoAssets(env);

    await env.DB.prepare(`
      INSERT OR REPLACE INTO video_assets
      (file_path, user_id, created_at)
      VALUES (?, ?, CURRENT_TIMESTAMP)
    `).bind(filePath, user.id).run();

    return json({
      success: true,
      filePath,
      message: "Your avatar photograph is uploaded and ready for animation. No credits were spent."
    });

  } catch (error) {
    console.error("MAGIC HOUR AVATAR UPLOAD ERROR:", error);

    return json({
      error: "Could not upload your avatar photograph. Please try again."
    }, 502);
  }
}

// Generate a video from an uploaded avatar photograph.
// Credits are spent only after explicit confirmation.
async function generateMagicHourVideo(request, env, user) {
  if (!(await canUseFeature(user, "ai_video_studio", env))) {
    return json({
      error: "You do not have permission to use AI Video Studio."
    }, 403);
  }

  if (!env.MAGIC_HOUR_API_KEY) {
    return json({
      error: "Magic Hour API key is not configured."
    }, 503);
  }

  const body = await readBody(request);

  if (!body || typeof body.prompt !== "string") {
    return json({
      error: "Please enter a video movement description."
    }, 400);
  }

  const prompt = body.prompt.trim();
  const imageFilePath = body.imageFilePath;

  if (!prompt || prompt.length > 1500) {
    return json({
      error: "Your video description must be between 1 and 1500 characters."
    }, 400);
  }

  if (
    typeof imageFilePath !== "string" ||
    imageFilePath.length > 500 ||
    !/^api-assets\/[A-Za-z0-9._/-]+$/.test(imageFilePath) ||
    imageFilePath.split("/").includes("..")
  ) {
    return json({
      error: "Please upload your avatar photograph before generating a video."
    }, 400);
  }

  await prepareVideoAssets(env);

  const ownedAsset = await env.DB.prepare(
    "SELECT file_path FROM video_assets WHERE file_path = ? AND user_id = ?"
  ).bind(imageFilePath, user.id).first();

  if (!ownedAsset) {
    return json({
      error: "This uploaded avatar does not belong to your account. Please upload your photograph again."
    }, 403);
  }

  if (body.confirmSpend !== true) {
    return json({
      error: "Video generation requires your confirmation before credits are spent.",
      confirmationRequired: true
    }, 400);
  }

  // Verify the image-to-video estimate immediately before generation.
  const estimateResponse = await estimateMagicHourVideo(env);
  const estimate = await estimateResponse.json().catch(() => ({}));

  if (!estimateResponse.ok || !estimate.success) {
    return json({
      error: estimate.error || "Could not verify the video generation cost."
    }, 502);
  }

  // Verify the current account balance.
  const accountResponse = await getMagicHourAccount(env);
  const account = await accountResponse.json().catch(() => ({}));

  if (!accountResponse.ok || !account.success) {
    return json({
      error: account.error || "Could not verify the Magic Hour credit balance."
    }, 502);
  }

  const availableCredits = Number(account.credits);
  const requiredCredits = Number(estimate.estimatedCredits);

  if (
    !Number.isFinite(availableCredits) ||
    !Number.isFinite(requiredCredits)
  ) {
    return json({
      error: "Could not verify the available or required Magic Hour credits."
    }, 502);
  }

  if (availableCredits < requiredCredits) {
    return json({
      error: "You do not have enough Magic Hour credits for this video.",
      availableCredits,
      requiredCredits
    }, 402);
  }

  // Prevent repeated submissions from the same account.
  let reserved;

  try {
    reserved = await reserveVideoRequest(env, user.id);
  } catch (error) {
    console.error("VIDEO REQUEST LIMIT ERROR:", error);

    return json({
      error: "Could not verify the video request limit. Please try again."
    }, 500);
  }

  if (!reserved) {
    return json({
      error: "Please wait 60 seconds before submitting another video.",
      retryAfterSeconds: 60
    }, 429);
  }

  try {
    const response = await fetch(
      `${MAGIC_HOUR_API}/v1/image-to-video`,
      {
        method: "POST",
        headers: {
          "Accept": "application/json",
          "Content-Type": "application/json",
          "Authorization": `Bearer ${env.MAGIC_HOUR_API_KEY}`,
          "Idempotency-Key": randomId()
        },
        body: JSON.stringify({
          name: typeof body.name === "string"
            ? body.name.trim().slice(0, 100) || "OLAKELLY DEEPS Avatar Animation"
            : "OLAKELLY DEEPS Avatar Animation",
          model: VIDEO_MODEL,
          resolution: VIDEO_RESOLUTION,
          end_seconds: VIDEO_DURATION,
          audio: false,
          assets: {
            image_file_path: imageFilePath
          },
          style: {
            prompt
          }
        })
      }
    );

    const data = await response.json().catch(() => ({}));

    if (!response.ok) {
      console.error("MAGIC HOUR VIDEO CREATE ERROR:", response.status);

      return json({
        error: response.status === 402
          ? "Magic Hour reports that there are not enough credits."
          : "Magic Hour could not start avatar animation.",
        providerStatus: response.status
      }, response.status === 402 ? 402 : 502);
    }

    const projectId =
      data.project_id ||
      data.projectId ||
      data.id ||
      data.project?.id ||
      data.data?.project_id ||
      data.data?.id;

    if (!projectId || typeof projectId !== "string") {
      console.error("MAGIC HOUR VIDEO CREATE RESPONSE INVALID");

      return json({
        error: "Magic Hour received the request but did not return a project ID. Check your Magic Hour projects before trying again.",
        submitted: true
      }, 502);
    }

    return json({
      success: true,
      provider: "Magic Hour",
      projectId,
      status: data.status || "QUEUED",
      model: VIDEO_MODEL,
      duration: VIDEO_DURATION,
      resolution: VIDEO_RESOLUTION,
      estimatedCredits: requiredCredits,
      message: "Your avatar animation has been submitted to Magic Hour."
    });

  } catch (error) {
    console.error("MAGIC HOUR VIDEO GENERATION ERROR:", error);

    return json({
      error: "Could not submit the video request. Check your Magic Hour projects before retrying."
    }, 502);
  }
}

// Check progress of a submitted video.
async function checkMagicHourVideo(request, env, user) {
  if (!(await canUseFeature(user, "ai_video_studio", env))) {
    return json({
      error: "You do not have permission to use AI Video Studio."
    }, 403);
  }

  if (!env.MAGIC_HOUR_API_KEY) {
    return json({
      error: "Magic Hour API key is not configured."
    }, 503);
  }

  const url = new URL(request.url);
  const projectId = url.searchParams.get("projectId");

  if (
    !projectId ||
    projectId.length > 200 ||
    !/^[a-zA-Z0-9_-]+$/.test(projectId)
  ) {
    return json({
      error: "A valid video project ID is required."
    }, 400);
  }

  try {
    const response = await fetch(
      `${MAGIC_HOUR_API}/v1/video-projects/${encodeURIComponent(projectId)}`,
      {
        method: "GET",
        headers: {
          "Accept": "application/json",
          "Authorization": `Bearer ${env.MAGIC_HOUR_API_KEY}`
        }
      }
    );

    const data = await response.json().catch(() => ({}));

    if (!response.ok) {
      console.error("MAGIC HOUR VIDEO STATUS ERROR:", response.status);

      return json({
        error: "Could not check the Magic Hour video status.",
        providerStatus: response.status
      }, 502);
    }

    const status =
      data.status ||
      data.project?.status ||
      data.data?.status ||
      "UNKNOWN";

    const downloads =
      data.downloads ||
      data.project?.downloads ||
      data.data?.downloads ||
      [];

    const firstDownload = Array.isArray(downloads)
      ? downloads[0]
      : null;

    const videoUrl =
      typeof firstDownload === "string"
        ? firstDownload
        : firstDownload?.url ||
          firstDownload?.download_url ||
          null;

    return json({
      success: true,
      provider: "Magic Hour",
      projectId,
      status,
      videoUrl,
      message:
        String(status).toLowerCase() === "complete"
          ? "Your video is ready."
          : "Your video is still processing. Check again shortly."
    });

  } catch (error) {
    console.error("MAGIC HOUR VIDEO STATUS CONNECTION ERROR:", error);

    return json({
      error: "Could not connect to Magic Hour to check the video."
    }, 502);
  }
}

async function handle(request, env) {
  const url = new URL(request.url);
  const path = url.pathname;
  const method = request.method;

  if (path === "/api/health" && method === "GET") {
    return json({
      status: "online",
      app: "OLAKELLY DEEPS",
      imageProvider: "Cloudflare Workers AI",
      imageModel: IMAGE_MODEL,
      videoProvider: "Magic Hour",
      videoModel: VIDEO_MODEL,
      videoTool: "image-to-video",
      videoConnection: env.MAGIC_HOUR_API_KEY
        ? "configured"
        : "not_configured"
    });
  }

  // Initial Super Admin setup
  if (path === "/api/setup" && method === "POST") {
    const body = await readBody(request);

    if (!body) {
      return json({ error: "Invalid request body." }, 400);
    }

    if (!env.ADMIN_SETUP_KEY ||
        body.setupKey !== env.ADMIN_SETUP_KEY) {
      return json({ error: "Setup key is incorrect." }, 403);
    }

    if (!body.username || !body.password ||
        body.password.length < 12) {
      return json({
        error: "Username and a password of at least 12 characters are required."
      }, 400);
    }

    const count = await env.DB.prepare(
      "SELECT COUNT(*) AS total FROM users"
    ).first();

    if (count.total > 0) {
      return json({
        error: "Initial setup has already been completed."
      }, 409);
    }

    const id = randomId();

    await env.DB.prepare(
      `INSERT INTO users
       (id, username, password_hash, role, status)
       VALUES (?, ?, ?, 'admin', 'active')`
    ).bind(
      id,
      body.username.trim(),
      await passwordHash(body.password)
    ).run();

    return json({
      success: true,
      message: "Super Admin created. You can now log in."
    });
  }

  // Login
  if (path === "/api/login" && method === "POST") {
    const body = await readBody(request);

    if (!body || !body.username || !body.password || !body.deviceId) {
      return json({
        error: "Username, password and device ID are required."
      }, 400);
    }

    const user = await env.DB.prepare(
      "SELECT * FROM users WHERE username = ?"
    ).bind(body.username.trim()).first();

    if (!user ||
        !(await checkPassword(body.password, user.password_hash))) {
      return json({
        error: "Incorrect username or password."
      }, 401);
    }

    if (user.status !== "active") {
      return json({
        error: "This account is not active."
      }, 403);
    }

    const deviceHash = await hash(body.deviceId);

    if (user.device_key_hash &&
        user.device_key_hash !== deviceHash) {
      return json({
        error: "This account is registered to another device. Contact the Super Admin."
      }, 403);
    }

    if (!user.device_key_hash) {
      await env.DB.prepare(
        `UPDATE users
         SET device_key_hash = ?, device_bound_at = CURRENT_TIMESTAMP
         WHERE id = ?`
      ).bind(deviceHash, user.id).run();
    }

    await env.DB.prepare(
      "DELETE FROM sessions WHERE user_id = ?"
    ).bind(user.id).run();

    const sid = await createSession(user, deviceHash, env);

    return json({
      success: true,
      user: {
        id: user.id,
        username: user.username,
        role: user.role
      }
    }, 200, {
      "Set-Cookie": cookie(sid)
    });
  }

  // Logout
  if (path === "/api/logout" && method === "POST") {
    const sid = getCookie(request);

    if (sid) {
      await env.DB.prepare(
        "DELETE FROM sessions WHERE id = ?"
      ).bind(sid).run();
    }

    return json({ success: true }, 200, {
      "Set-Cookie": "deeps_session=; HttpOnly; Secure; SameSite=Strict; Path=/; Max-Age=0"
    });
  }

  // Current user
  if (path === "/api/me" && method === "GET") {
    const user = await currentUser(request, env);

    if (!user || user.status !== "active") {
      return json({ error: "Not signed in." }, 401);
    }

    const permissions = await getPermissions(user.id, env);

    return json({ user, permissions });
  }

  // AI Image Studio
  if (path === "/api/image/generate" && method === "POST") {
    const user = await currentUser(request, env);

    if (!user || user.status !== "active") {
      return json({ error: "Please sign in first." }, 401);
    }

    return generateImage(request, env, user);
  }

  // Magic Hour balance check
  if (path === "/api/video/account" && method === "GET") {
    const user = await currentUser(request, env);

    if (!user || user.status !== "active") {
      return json({ error: "Please sign in first." }, 401);
    }

    if (!(await canUseFeature(user, "ai_video_studio", env))) {
      return json({
        error: "You do not have permission to use AI Video Studio."
      }, 403);
    }

    return getMagicHourAccount(env);
  }

  // Image-to-video cost estimate
  if (path === "/api/video/estimate" && method === "GET") {
    const user = await currentUser(request, env);

    if (!user || user.status !== "active") {
      return json({ error: "Please sign in first." }, 401);
    }

    if (!(await canUseFeature(user, "ai_video_studio", env))) {
      return json({
        error: "You do not have permission to use AI Video Studio."
      }, 403);
    }

    return estimateMagicHourVideo(env);
  }

  // Upload saved avatar photograph
  if (path === "/api/video/upload-avatar" && method === "POST") {
    const user = await currentUser(request, env);

    if (!user || user.status !== "active") {
      return json({ error: "Please sign in first." }, 401);
    }

    return uploadMagicHourAvatar(request, env, user);
  }

  // Submit an approved avatar animation
  if (path === "/api/video/generate" && method === "POST") {
    const user = await currentUser(request, env);

    if (!user || user.status !== "active") {
      return json({ error: "Please sign in first." }, 401);
    }

    return generateMagicHourVideo(request, env, user);
  }

  // Check video status
  if (path === "/api/video/status" && method === "GET") {
    const user = await currentUser(request, env);

    if (!user || user.status !== "active") {
      return json({ error: "Please sign in first." }, 401);
    }

    return checkMagicHourVideo(request, env, user);
  }

  // Admin routes
  if (path.startsWith("/api/admin/")) {
    const admin = await requireAdmin(request, env);

    if (!admin) {
      return json({ error: "Admin access required." }, 403);
    }

    // List users
    if (path === "/api/admin/users" && method === "GET") {
      const result = await env.DB.prepare(
        `SELECT id, username, role, status, device_bound_at, created_at
         FROM users
         ORDER BY created_at DESC`
      ).all();

      return json({ users: result.results || [] });
    }

    // Create account
    if (path === "/api/admin/users" && method === "POST") {
      const body = await readBody(request);

      if (!body || !body.username || !body.password ||
          body.password.length < 12) {
        return json({
          error: "Username and password of at least 12 characters are required."
        }, 400);
      }

      const username = body.username.trim();

      if (!username) {
        return json({ error: "Username is required." }, 400);
      }

      const existing = await env.DB.prepare(
        "SELECT id FROM users WHERE username = ?"
      ).bind(username).first();

      if (existing) {
        return json({ error: "That username already exists." }, 409);
      }

      const id = randomId();

      await env.DB.prepare(
        `INSERT INTO users
         (id, username, password_hash, role, status)
         VALUES (?, ?, ?, 'user', 'active')`
      ).bind(
        id,
        username,
        await passwordHash(body.password)
      ).run();

      return json({
        success: true,
        id,
        message: "Account created successfully."
      });
    }

    const match = path.match(
      /^\/api\/admin\/users\/([^/]+)(?:\/(status|release-device|reset-password|permissions))?$/
    );

    if (match) {
      const id = match[1];
      const action = match[2];

      const target = await env.DB.prepare(
        "SELECT id, username, role, status FROM users WHERE id = ?"
      ).bind(id).first();

      if (!target) {
        return json({ error: "User account not found." }, 404);
      }

      if (target.role === "admin") {
        return json({
          error: "This action cannot be performed on an admin account."
        }, 403);
      }

      // Delete account
      if (!action && method === "DELETE") {
        await env.DB.prepare(
          "DELETE FROM sessions WHERE user_id = ?"
        ).bind(id).run();

        await env.DB.prepare(
          "DELETE FROM permissions WHERE user_id = ?"
        ).bind(id).run();

        await env.DB.prepare(
          "DELETE FROM projects WHERE user_id = ?"
        ).bind(id).run();

        await env.DB.prepare(
          "DELETE FROM video_generation_limits WHERE user_id = ?"
        ).bind(id).run();

        await env.DB.prepare(
          "DELETE FROM video_assets WHERE user_id = ?"
        ).bind(id).run();

        await env.DB.prepare(
          "DELETE FROM users WHERE id = ?"
        ).bind(id).run();

        return json({ success: true });
      }

      // Suspend or activate
      if (action === "status" && method === "PATCH") {
        const body = await readBody(request);

        if (!body || !["active", "suspended"].includes(body.status)) {
          return json({ error: "Invalid status." }, 400);
        }

        await env.DB.prepare(
          "UPDATE users SET status = ? WHERE id = ?"
        ).bind(body.status, id).run();

        if (body.status === "suspended") {
          await env.DB.prepare(
            "DELETE FROM sessions WHERE user_id = ?"
          ).bind(id).run();
        }

        return json({ success: true });
      }

      // Release device
      if (action === "release-device" && method === "POST") {
        await env.DB.prepare(
          `UPDATE users
           SET device_key_hash = NULL, device_bound_at = NULL
           WHERE id = ?`
        ).bind(id).run();

        await env.DB.prepare(
          "DELETE FROM sessions WHERE user_id = ?"
        ).bind(id).run();

        return json({ success: true });
      }

      // Reset password
      if (action === "reset-password" && method === "POST") {
        const body = await readBody(request);

        if (!body || !body.password || body.password.length < 12) {
          return json({
            error: "Password must be at least 12 characters."
          }, 400);
        }

        await env.DB.prepare(
          "UPDATE users SET password_hash = ? WHERE id = ?"
        ).bind(await passwordHash(body.password), id).run();

        await env.DB.prepare(
          "DELETE FROM sessions WHERE user_id = ?"
        ).bind(id).run();

        return json({ success: true });
      }

      // Get permissions
      if (action === "permissions" && method === "GET") {
        const permissions = await getPermissions(id, env);
        return json({ permissions });
      }

      // Save permissions
      if (action === "permissions" && method === "POST") {
        const body = await readBody(request);

        if (!body || !Array.isArray(body.permissions)) {
          return json({
            error: "Permissions must be an array."
          }, 400);
        }

        const submitted = new Map();

        for (const item of body.permissions) {
          if (!item ||
              typeof item.feature !== "string" ||
              !FEATURES.includes(item.feature) ||
              typeof item.enabled !== "boolean") {
            return json({
              error: "Invalid permission. Check the feature names and enabled values."
            }, 400);
          }

          submitted.set(item.feature, item.enabled);
        }

        const statements = [
          env.DB.prepare(
            "DELETE FROM permissions WHERE user_id = ?"
          ).bind(id)
        ];

        for (const feature of FEATURES) {
          statements.push(
            env.DB.prepare(
              `INSERT INTO permissions (user_id, feature, enabled)
               VALUES (?, ?, ?)`
            ).bind(
              id,
              feature,
              submitted.get(feature) === true ? 1 : 0
            )
          );
        }

        try {
          await env.DB.batch(statements);
        } catch (error) {
          console.error("PERMISSIONS SAVE ERROR:", error.message);

          return json({
            error: "Could not save permissions."
          }, 500);
        }

        const saved = await getPermissions(id, env);

        return json({
          success: true,
          message: "Permissions saved successfully.",
          permissions: saved
        });
      }
    }

    return json({
      error: "Admin endpoint not found."
    }, 404);
  }

  if (path.startsWith("/api/")) {
    return json({
      error: "API endpoint not found."
    }, 404);
  }

  return env.ASSETS.fetch(request);
}

export default {
  async fetch(request, env) {
    try {
      return await handle(request, env);
    } catch (error) {
      console.error("OLAKELLY DEEPS ERROR:", error);

      return json({
        error: "A server error occurred. Please try again."
      }, 500);
    }
  }
};
