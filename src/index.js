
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

const IMAGE_MODEL = "fal-ai/flux/dev";
const FAL_QUEUE_BASE = "https://queue.fal.run/fal-ai/flux";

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

// Submit a text-to-image generation request to fal.ai.
async function generateImage(request, env, user) {
  if (!(await canUseFeature(user, "ai_image_studio", env))) {
    return json({
      error: "You do not have permission to use AI Image Studio."
    }, 403);
  }

  if (!env.FAL_KEY) {
    return json({
      error: "Image generation service is not configured."
    }, 503);
  }

  const body = await readBody(request);

  if (!body || typeof body.prompt !== "string") {
    return json({ error: "Please enter an image description." }, 400);
  }

  const prompt = body.prompt.trim();

  if (!prompt || prompt.length > 1000) {
    return json({
      error: "Your image description must be between 1 and 1000 characters."
    }, 400);
  }

  const allowedSizes = [
    "square",
    "portrait",
    "landscape",
    "portrait_tall"
  ];

  const selectedSize = allowedSizes.includes(body.size)
    ? body.size
    : "square";

  const imageSizes = {
    square: "square",
    portrait: "portrait_4_3",
    landscape: "landscape_4_3",
    portrait_tall: "portrait_16_9"
  };

  try {
    const response = await fetch(
      `https://queue.fal.run/${IMAGE_MODEL}`,
      {
        method: "POST",
        headers: {
          "Authorization": `Key ${env.FAL_KEY}`,
          "Content-Type": "application/json"
        },
        body: JSON.stringify({
          prompt,
          image_size: imageSizes[selectedSize],
          num_images: 1,
          output_format: "jpeg",
          enable_safety_checker: true
        })
      }
    );

    const result = await response.json().catch(() => ({}));

    if (!response.ok) {
      console.error("FAL SUBMISSION ERROR:", response.status, result);

      return json({
        error: "fal.ai could not accept the image request. Check your fal.ai account and credits."
      }, 502);
    }

    if (!result.request_id) {
      return json({
        error: "The image service did not return a request ID."
      }, 502);
    }

    return json({
      success: true,
      requestId: result.request_id,
      status: result.status || "IN_QUEUE",
      message: "Your image request has been submitted."
    });

  } catch (error) {
    console.error("FAL CONNECTION ERROR:", error);

    return json({
      error: "Could not connect to the image generation service."
    }, 502);
  }
}

// Check generation progress and retrieve the finished image.
async function checkImageStatus(request, env, user, requestId) {
  if (!(await canUseFeature(user, "ai_image_studio", env))) {
    return json({
      error: "You do not have permission to use AI Image Studio."
    }, 403);
  }

  if (!env.FAL_KEY) {
    return json({
      error: "Image generation service is not configured."
    }, 503);
  }

  if (!/^[a-zA-Z0-9-]{10,80}$/.test(requestId)) {
    return json({ error: "Invalid image request ID." }, 400);
  }

  try {
    const headers = {
      "Authorization": `Key ${env.FAL_KEY}`
    };

    const statusResponse = await fetch(
      `${FAL_QUEUE_BASE}/requests/${encodeURIComponent(requestId)}/status`,
      { headers }
    );

    const statusData = await statusResponse.json().catch(() => ({}));

    if (!statusResponse.ok) {
      console.error("FAL STATUS ERROR:", statusData);

      return json({
        error: "Could not check image generation status."
      }, 502);
    }

    if (statusData.status !== "COMPLETED") {
      return json({
        success: true,
        status: statusData.status || "IN_PROGRESS",
        message: "Your image is still being generated."
      });
    }

    if (statusData.error) {
      return json({
        success: false,
        status: "FAILED",
        error: "Image generation failed. Please try again."
      }, 502);
    }

    const resultResponse = await fetch(
      `${FAL_QUEUE_BASE}/requests/${encodeURIComponent(requestId)}`,
      { headers }
    );

    const result = await resultResponse.json().catch(() => ({}));

    if (!resultResponse.ok || !Array.isArray(result.images) ||
        result.images.length === 0 || !result.images[0].url) {
      console.error("FAL RESULT ERROR:", result);

      return json({
        success: false,
        status: "FAILED",
        error: "The image service did not return a usable image."
      }, 502);
    }

    const images = result.images
      .filter(item =>
        item &&
        typeof item.url === "string" &&
        item.url.startsWith("https://")
      )
      .map(item => ({
        url: item.url,
        width: item.width || null,
        height: item.height || null,
        contentType: item.content_type || "image/jpeg"
      }));

    if (!images.length) {
      return json({
        success: false,
        status: "FAILED",
        error: "No valid image was returned."
      }, 502);
    }

    return json({
      success: true,
      status: "COMPLETED",
      prompt: result.prompt || "",
      images
    });

  } catch (error) {
    console.error("FAL STATUS CONNECTION ERROR:", error);

    return json({
      error: "Could not retrieve the generated image."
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
      app: "OLAKELLY DEEPS"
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

  // AI Image Studio: submit generation request
  if (path === "/api/image/generate" && method === "POST") {
    const user = await currentUser(request, env);

    if (!user || user.status !== "active") {
      return json({ error: "Please sign in first." }, 401);
    }

    return generateImage(request, env, user);
  }

  // AI Image Studio: check request and retrieve result
  if (path.startsWith("/api/image/status/") && method === "GET") {
    const user = await currentUser(request, env);

    if (!user || user.status !== "active") {
      return json({ error: "Please sign in first." }, 401);
    }

    const requestId = path.slice("/api/image/status/".length);

    return checkImageStatus(request, env, user, requestId);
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
          console.error(
            "PERMISSIONS SAVE ERROR:",
            error.message,
            error.stack
          );

          return json({
            error: "Could not save permissions.",
            details: error.message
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
        error: "A server error occurred. Please try again.",
        details: error.message
      }, 500);
    }
  }
};

