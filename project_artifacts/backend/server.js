/**
 * Smart Hotspot Manager - Production Backend Server
 * Node.js + Express + Socket.IO + PostgreSQL (PG Client)
 */

const express = require('express');
const http = require('http');
const socketIo = require('socket.io');
const jwt = require('jsonwebtoken');
const rateLimit = require('express-rate-limit');
const { Pool } = require('pg');
const cors = require('cors');

const app = express();
const server = http.createServer(app);
const io = socketIo(server, {
  cors: {
    origin: '*', // Adjust to specific origins in staging/production
    methods: ['GET', 'POST']
  }
});

const PORT = process.env.PORT || 8080;
const JWT_SECRET = process.env.JWT_SECRET || 'super_secure_portal_jwt_token_key';

// 1. Database Connection Configuration
const pool = new Pool({
  connectionString: process.env.DATABASE_URL || 'postgresql://admin:root@localhost:5432/hotspot_manager_db',
  ssl: process.env.DB_SSL === 'true' ? { rejectUnauthorized: false } : false
});

// Test connection
pool.query('SELECT NOW()', (err, res) => {
  if (err) {
    console.error('❌ Database connection failure:', err.stack);
  } else {
    console.log('✅ PostgreSQL engine attached at:', res.rows[0].now);
  }
});

// 2. Middlewares & Security Settings
app.use(cors());
app.use(express.json());

// API Rate Limiter
const apiLimiter = rateLimit({
  windowMs: 15 * 60 * 1000, // 15 minutes
  max: 100, // Limit each IP to 100 requests per windowMs
  message: 'Too many client requests from this IP subnet. Rate limit exceeded.'
});
app.use('/api/', apiLimiter);

// JWT Middleware for Admin Authorization
const authenticateAdmin = (req, res, next) => {
  const authHeader = req.headers['authorization'];
  const token = authHeader && authHeader.split(' ')[1];

  if (!token) return res.status(401).json({ error: 'OAuth2 bearer admin credentials missing.' });

  jwt.verify(token, JWT_SECRET, (err, decoded) => {
    if (err) return res.status(403).json({ error: 'Revoked or invalid administration token signature.' });
    req.admin = decoded;
    next();
  });
};

// 3. REST API ENDPOINTS

// Admin JWT Authentication Route
app.post('/api/admin/login', (req, res) => {
  const { username, password } = req.body;
  // Simple check for simulation. Replace with hashing + DB lookups in prod
  if (username === 'admin' && password === 'hotspotpassword2026') {
    const token = jwt.sign({ username }, JWT_SECRET, { expiresIn: '24h' });
    return res.json({ token });
  }
  return res.status(401).json({ error: 'Auth failed: Invalid credentials.' });
});

// POST /device/connect (Triggered by DHCP or captive browser landing)
app.post('/device/connect', async (req, res) => {
  const { id, ip, mac, name, user_agent } = req.body;

  if (!id || !ip) {
    return res.status(400).json({ error: 'Missing session ID or subnet IP lease context.' });
  }

  const client = await pool.connect();
  try {
    await client.query('BEGIN');
    
    // Insert/Refresh IP details
    const selectRes = await client.query('SELECT id FROM devices WHERE id = $1', [id]);
    const connectedAt = Date.now();

    if (selectRes.rowCount === 0) {
      await client.query(
        `INSERT INTO devices (id, ip, mac, name, user_agent, connected_at, last_activity_at, status, data_usage_mb)
         VALUES ($1, $2, $3, $4, $5, $6, $6, 'ONLINE', 0.0)`,
        [id, ip, mac || 'UNKNOWN', name || 'Generic Client', user_agent || 'Unknown UA', connectedAt]
      );
      
      // Default NOT_REQUESTED permissions setup
      await client.query(
        `INSERT INTO permissions (device_id, location, camera, microphone, notifications)
         VALUES ($1, 'NOT_REQUESTED', 'NOT_REQUESTED', 'NOT_REQUESTED', 'NOT_REQUESTED')`,
        [id]
      );
    } else {
      await client.query(
        `UPDATE devices SET status = 'ONLINE', last_activity_at = $2, ip = $3 WHERE id = $1`,
        [id, connectedAt, ip]
      );
    }

    // Insert history trace log
    const logRes = await client.query(
      `INSERT INTO logs (device_id, event, details, timestamp)
       VALUES ($1, 'CONNECTED', 'Redirected to captive portal landing page.', $2) RETURNING id`,
      [id, connectedAt]
    );

    await client.query('COMMIT');

    // Notify administrators via Websockets in real-time
    io.emit('device_connected', { id, ip, mac, name, connectedAt });
    io.emit('activity_log', {
      id: logRes.rows[0].id,
      device_id: id,
      deviceName: name,
      event: 'CONNECTED',
      details: 'Redirected to captive portal landing page.',
      timestamp: connectedAt
    });

    return res.status(200).json({ success: true, message: 'Tunnel opened. Captive portal required.' });
  } catch (error) {
    await client.query('ROLLBACK');
    console.error('Error during connection sequence:', error);
    return res.status(500).json({ error: 'Database transaction error.' });
  } finally {
    client.release();
  }
});

// GET /devices - Fetch all connected leases
app.get('/devices', async (req, res) => {
  try {
    const devicesRes = await pool.query('SELECT * FROM devices ORDER BY connected_at DESC');
    return res.json(devicesRes.rows);
  } catch (error) {
    console.error(error);
    return res.status(500).json({ error: 'Database retrieval issue.' });
  }
});

// GET /device/:id - Detailed audit lease
app.get('/device/:id', async (req, res) => {
  const { id } = req.params;
  try {
    const deviceRes = await pool.query('SELECT * FROM devices WHERE id = $1', [id]);
    if (deviceRes.rowCount === 0) return res.status(404).json({ error: 'Client session missing.' });

    const permRes = await pool.query('SELECT * FROM permissions WHERE device_id = $1', [id]);
    const logsRes = await pool.query('SELECT * FROM logs WHERE device_id = $1 ORDER BY timestamp DESC LIMIT 50', [id]);

    return res.json({
      device: deviceRes.rows[0],
      permissions: permRes.rows[0] || null,
      logs: logsRes.rows
    });
  } catch (error) {
    console.error(error);
    return res.status(500).json({ error: 'SQL query lookup execution error.' });
  }
});

// POST /permissions/update - Explicit browser consent form submitted
app.post('/permissions/update', async (req, res) => {
  const { device_id, location, camera, microphone, notifications } = req.body;

  if (!device_id) return res.status(400).json({ error: 'Missing session identifier.' });

  const client = await pool.connect();
  try {
    await client.query('BEGIN');

    // Update table
    await client.query(
      `UPDATE permissions 
       SET location = COALESCE($2, location), 
           camera = COALESCE($3, camera), 
           microphone = COALESCE($4, microphone), 
           notifications = COALESCE($5, notifications)
       WHERE device_id = $1`,
      [device_id, location, camera, microphone, notifications]
    );

    // Fetch device name to populate logs accurately
    const devRes = await client.query('SELECT name FROM devices WHERE id = $1', [device_id]);
    const devName = devRes.rowCount > 0 ? devRes.rows[0].name : 'Unknown';

    const timestamp = Date.now();
    const details = `Consent set -> Location: ${location} | Camera: ${camera} | Mic: ${microphone} | Notifications: ${notifications}`;

    const logRes = await client.query(
      `INSERT INTO logs (device_id, event, details, timestamp)
       VALUES ($1, 'PERMISSION_SET', $2, $3) RETURNING id`,
      [device_id, details, timestamp]
    );

    await client.query('COMMIT');

    // Broadcast WebSocket updates
    io.emit('permission_updated', { device_id, location, camera, microphone, notifications });
    io.emit('activity_log', {
      id: logRes.rows[0].id,
      device_id,
      deviceName: devName,
      event: 'PERMISSION_SET',
      details,
      timestamp
    });

    return res.json({ success: true, status: 'Authorized successfully.' });
  } catch (error) {
    await client.query('ROLLBACK');
    console.error(error);
    return res.status(500).json({ error: 'Database consent tracking failure.' });
  } finally {
    client.release();
  }
});

// GET /stats - Portal general metrics dashboard
app.get('/stats', async (req, res) => {
  try {
    const totalRes = await pool.query('SELECT COUNT(*) FROM devices');
    const activeRes = await pool.query("SELECT COUNT(*) FROM devices WHERE status = 'ONLINE'");
    const offlineRes = await pool.query("SELECT COUNT(*) FROM devices WHERE status = 'OFFLINE'");
    const logsCount = await pool.query("SELECT COUNT(*) FROM logs");

    // Percentage of devices that granted Location or camera
    const consentedRes = await pool.query(
      `SELECT COUNT(DISTINCT device_id) FROM permissions 
       WHERE location = 'GRANTED' OR camera = 'GRANTED' OR microphone = 'GRANTED' OR notifications = 'GRANTED'`
    );

    const totalCount = parseInt(totalRes.rows[0].count, 10);
    const consentedCount = parseInt(consentedRes.rows[0].count, 10);
    const acceptanceRate = totalCount === 0 ? 0 : Math.round((consentedCount / totalCount) * 100);

    return res.json({
      metrics: {
        totalDevices: totalCount,
        activeDevices: parseInt(activeRes.rows[0].count, 10),
        offlineDevices: parseInt(offlineRes.rows[0].count, 10),
        logsLogged: parseInt(logsCount.rows[0].count, 10),
        permissionAcceptanceRate: acceptanceRate
      }
    });
  } catch (error) {
    console.error(error);
    return res.status(500).json({ error: 'Telemetry analysis calculation issues.' });
  }
});

// 4. WEBSOCKET REAL-TIME SOCKET EVENTS ENGINE
io.on('connection', (socket) => {
  console.log(`📡 Socket connection initialized: ${socket.id}`);

  // Device telemetry periodic heartbeats or packet usage update
  socket.on('traffic_packet', async (data) => {
    const { id, data_mb } = data;
    if (!id || !data_mb) return;

    try {
      await pool.query(
        `UPDATE devices SET data_usage_mb = data_usage_mb + $2, last_activity_at = $3 WHERE id = $1`,
        [id, parseFloat(data_mb), Date.now()]
      );
    } catch (e) {
      console.error('Socket telemetry failed:', e);
    }
  });

  socket.on('disconnect', () => {
    console.log(`🔌 Socket de-registered: ${socket.id}`);
  });
});

// Start listening
server.listen(PORT, () => {
  console.log(`🚀 Gateway System running live on http://localhost:${PORT}`);
});
