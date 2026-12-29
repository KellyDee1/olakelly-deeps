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
  const [salt, expected] = (stored || "").split(".");
  if (!salt || !expected) return false;

  const actual = await passwordHash(password, salt);
  return actual === stored;
}

function cookie(value) {
  return `deeps_session=${value}; HttpOnly; Secure; SameSite=Strict; Path=/; Max-Age=604800`;
}

function clearCookie() {
  return "deeps_session=; HttpOnly; Secure; SameSite=Strict; Path=/; Max-Age=0";
}

function getCookie(request) {
  const item = (request.headers.get("Cookie") || "")
    .split(";")
    .map(x => x.trim())
    .find(x => x.startsWith("deeps_session="));

  return item ? item.split("=").slice(1).join("=") : null;
}

async function readBody(request) {
  try {
    return await request.json();
  } catch {
    return null;
  }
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

  return user &&
    user.role === "admin" &&
    user.status === "active"
    ? user
    : null;
}

async function createSession(user, deviceHash, env) {
  const sid = randomId() + randomId();

  await env.DB.prepare(
    `INSERT INTO sessions (id, user_id, device_key_hash, expires_at)
     VALUES (?, ?, ?, datetime('now', '+7 days'))`
  ).bind(sid, user.id, deviceHash).run();

  return sid;
}

async function getPermissions(userId, env) {
  const result = await env.DB.prepare(
    "SELECT feature, enabled FROM permissions WHERE user_id = ?"
  ).bind(userId).all();

  return result.results || [];
}

async function handle(request, env) {
  const url = new URL(request.url);
  const path = url.pathname;
  const method = request.method;

  // Health check
  if (path === "/api/health" && method === "GET") {
    return json({
      status: "online",
      app: "OLAKELLY DEEPS"
    });
  }

  // One-time initial Super Admin setup
  if (path === "/api/setup" && method === "POST") {
    const body = await readBody(request);

    if (!body) {
      return json({ error: "Invalid request." }, 400);
    }

    if (
      !env.ADMIN_SETUP_KEY ||
      body.setupKey !== env.ADMIN_SETUP_KEY
    ) {
      return json({ error: "Setup key is incorrect." }, 403);
    }

    if (
      typeof body.username !== "string" ||
      !body.username.trim() ||
      typeof body.password !== "string" ||
      body.password.length < 12
    ) {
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
      `INSERT INTO users (id, username, password_hash, role, status)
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

    if (
      !body ||
      typeof body.username !== "string" ||
      typeof body.password !== "string" ||
      typeof body.deviceId !== "string" ||
      !body.username.trim() ||
      !body.password ||
      !body.deviceId
    ) {
      return json({
        error: "Username, password and device ID are required."
      }, 400);
    }

    const user = await env.DB.prepare(
      "SELECT * FROM users WHERE username = ?"
    ).bind(body.username.trim()).first();

    if (
      !user ||
      !(await checkPassword(body.password, user.password_hash))
    ) {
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

    if (
      user.device_key_hash &&
      user.device_key_hash !== deviceHash
    ) {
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
      "Set-Cookie": clearCookie()
    });
  }

  // Current signed-in user and permissions
  if (path === "/api/me" && method === "GET") {
    const user = await currentUser(request, env);

    if (!user || user.status !== "active") {
      return json({ error: "Not signed in." }, 401);
    }

    const permissions = await getPermissions(user.id, env);

    return json({
      user,
      permissions
    });
  }

  // All admin routes require an active admin session
  if (path.startsWith("/api/admin/")) {
    const admin = await requireAdmin(request, env);

    if (!admin) {
      return json({ error: "Admin access required." }, 403);
    }

    // List users
    if (path === "/api/admin/users" && method === "GET") {
      const result = await env.DB.prepare(
        `SELECT id, username, role, status, device_bound_at, created_at
         FROM users ORDER BY created_at DESC`
      ).all();

      return json({ users: result.results || [] });
    }

    // Create user
    if (path === "/api/admin/users" && method === "POST") {
      const body = await readBody(request);

      if (
        !body ||
        typeof body.username !== "string" ||
        !body.username.trim() ||
        typeof body.password !== "string" ||
        body.password.length < 12
      ) {
        return json({
          error: "Username and password of at least 12 characters are required."
        }, 400);
      }

      const id = randomId();

      try {
        await env.DB.prepare(
          `INSERT INTO users (id, username, password_hash, role, status)
           VALUES (?, ?, ?, 'user', 'active')`
        ).bind(
          id,
          body.username.trim(),
          await passwordHash(body.password)
        ).run();
      } catch {
        return json({
          error: "Could not create this account. Check whether the username already exists."
        }, 409);
      }

      return json({ success: true, id });
    }

    const match = path.match(
      /^\/api\/admin\/users\/([^/]+)(?:\/(status|release-device|reset-password|permissions))?$/
    );

    if (match) {
      const id = decodeURIComponent(match[1]);
      const action = match[2];

      const target = await env.DB.prepare(
        "SELECT id, role FROM users WHERE id = ?"
      ).bind(id).first();

      if (!target) {
        return json({ error: "User not found." }, 404);
      }

      // Prevent changes to the Super Admin account
      if (target.role === "admin" && id === admin.id) {
        return json({
          error: "This action cannot be performed on your own admin account."
        }, 403);
      }

      // Delete user
      if (!action && method === "DELETE") {
        if (id === admin.id) {
          return json({ error: "You cannot delete yourself." }, 400);
        }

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

      // Suspend or activate user
      if (action === "status" && method === "PATCH") {
        const body = await readBody(request);

        if (
          !body ||
          !["active", "suspended"].includes(body.status)
        ) {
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

      // Release registered device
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

      // Reset user password
      if (action === "reset-password" && method === "POST") {
        const body = await readBody(request);

        if (
          !body ||
          typeof body.password !== "string" ||
          body.password.length < 12
        ) {
          return json({
            error: "Password must be at least 12 characters."
          }, 400);
        }

        await env.DB.prepare(
          "UPDATE users SET password_hash = ? WHERE id = ?"
        ).bind(
          await passwordHash(body.password),
          id
        ).run();

        await env.DB.prepare(
          "DELETE FROM sessions WHERE user_id = ?"
        ).bind(id).run();

        return json({ success: true });
      }

      // Load a user's saved permissions
      if (action === "permissions" && method === "GET") {
        const permissions = await getPermissions(id, env);

        return json({ permissions });
      }

      // Save a user's permissions
      if (action === "permissions" && method === "POST") {
        const body = await readBody(request);

        if (
          !body ||
          !Array.isArray(body.permissions)
        ) {
          return json({
            error: "Permissions must be an array."
          }, 400);
        }

        const submitted = new Map();

        for (const item of body.permissions) {
          if (
            !item ||
            typeof item.feature !== "string" ||
            !FEATURES.includes(item.feature) ||
            typeof item.enabled !== "boolean"
          ) {
            return json({
              error: "One or more permission values are invalid."
            }, 400);
          }

          submitted.set(item.feature, item.enabled);
        }

        // Replace all saved permissions for this user.
        await env.DB.prepare(
          "DELETE FROM permissions WHERE user_id = ?"
        ).bind(id).run();

        for (const feature of FEATURES) {
          const enabled = submitted.get(feature) === true;

          await env.DB.prepare(
            `INSERT INTO permissions (id, user_id, feature, enabled)
             VALUES (?, ?, ?, ?)`
          ).bind(
            randomId(),
            id,
            feature,
            enabled ? 1 : 0
          ).run();
        }

        return json({
          success: true,
          permissions: await getPermissions(id, env)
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
