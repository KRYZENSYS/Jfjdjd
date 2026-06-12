-- Production PostgreSQL Database DDL
-- For Smart Hotspot Manager

-- 1. Create table for tracking connected device session state
CREATE TABLE IF NOT EXISTS devices (
    id VARCHAR(50) PRIMARY KEY, -- generated Session UUID / String
    ip VARCHAR(45) NOT NULL, -- IPv4 or IPv6 support
    mac VARCHAR(17) DEFAULT 'UNKNOWN', -- MAC Address representation
    name VARCHAR(255) DEFAULT 'Unnamed Client',
    user_agent TEXT,
    connected_at BIGINT NOT NULL, -- Epoch UNIX Milliseconds
    last_activity_at BIGINT NOT NULL,
    status VARCHAR(15) DEFAULT 'ONLINE', -- ONLINE, OFFLINE, BLOCKED
    data_usage_mb DOUBLE PRECISION DEFAULT 0.0
);

-- Index on IP and MAC for fast subnet caching/routing lookups
CREATE INDEX IF NOT EXISTS idx_devices_ip ON devices(ip);
CREATE INDEX IF NOT EXISTS idx_devices_mac ON devices(mac);

-- 2. Create table for GDPR explicit permissions / consents
CREATE TABLE IF NOT EXISTS permissions (
    device_id VARCHAR(50) PRIMARY KEY REFERENCES devices(id) ON DELETE CASCADE,
    location VARCHAR(20) DEFAULT 'NOT_REQUESTED', -- GRANTED, DENIED, NOT_REQUESTED
    camera VARCHAR(20) DEFAULT 'NOT_REQUESTED',
    microphone VARCHAR(20) DEFAULT 'NOT_REQUESTED',
    notifications VARCHAR(20) DEFAULT 'NOT_REQUESTED'
);

-- 3. Create table for system logs and events trace logs
CREATE TABLE IF NOT EXISTS logs (
    id SERIAL PRIMARY KEY,
    device_id VARCHAR(50) REFERENCES devices(id) ON DELETE CASCADE,
    event VARCHAR(50) NOT NULL, -- CONNECTED, DISCONNECTED, PERMISSION_SET, BLOCKED, TRAFFIC_UPDATE
    details TEXT,
    timestamp BIGINT NOT NULL DEFAULT (extract(epoch from now()) * 1000)::BIGINT
);

-- Index on logs timestamp for rapid history scrolling
CREATE INDEX IF NOT EXISTS idx_logs_timestamp ON logs(timestamp DESC);
