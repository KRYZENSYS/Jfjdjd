import 'dart:async';
import 'package:flutter/material.dart';
import 'package:socket_io_client/socket_io_client.dart' as IO;
import 'package:http/http.dart' as http;
import 'dart:convert';

void main() {
  runApp(const SmartHotspotAdminApp());
}

class SmartHotspotAdminApp extends StatelessWidget {
  const SmartHotspotAdminApp({super.key});

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'Smart Hotspot Admin',
      theme: ThemeData(
        useMaterial3: true,
        colorScheme: ColorScheme.fromSeed(
          seedColor: Colors.blue,
          brightness: Brightness.dark,
        ),
      ),
      home: const AdminDashboardScreen(),
    );
  }
}

// --- DATA MODELS ---
class HotspotDevice {
  final String id;
  final String ip;
  final String mac;
  final String name;
  final String userAgent;
  final String status;
  final double dataUsageMb;
  final int connectedAt;

  HotspotDevice({
    required this.id,
    required this.ip,
    required this.mac,
    required this.name,
    required this.userAgent,
    required this.status,
    required this.dataUsageMb,
    required this.connectedAt,
  });

  factory HotspotDevice.fromJson(Map<String, dynamic> json) {
    return HotspotDevice(
      id: json['id'] ?? '',
      ip: json['ip'] ?? '',
      mac: json['mac'] ?? '',
      name: json['name'] ?? 'Generic Device',
      userAgent: json['user_agent'] ?? '',
      status: json['status'] ?? 'OFFLINE',
      dataUsageMb: (json['data_usage_mb'] ?? 0.0).toDouble(),
      connectedAt: json['connected_at'] ?? 0,
    );
  }
}

class SystemLog {
  final int id;
  final String deviceId;
  final String deviceName;
  final String event;
  final String details;
  final int timestamp;

  SystemLog({
    required this.id,
    required this.deviceId,
    required this.deviceName,
    required this.event,
    required this.details,
    required this.timestamp,
  });

  factory SystemLog.fromJson(Map<String, dynamic> json) {
    return SystemLog(
      id: json['id'] ?? 0,
      deviceId: json['device_id'] ?? '',
      deviceName: json['device_name'] ?? 'Unknown Client',
      event: json['event'] ?? 'INFO',
      details: json['details'] ?? '',
      timestamp: json['timestamp'] ?? 0,
    );
  }
}

// --- STATE MANAGEMENT & MAIN SCREEN ---
class AdminDashboardScreen extends StatefulWidget {
  const AdminDashboardScreen({super.key});

  @override
  State<AdminDashboardScreen> createState() => _AdminDashboardScreenState();
}

class _AdminDashboardScreenState extends State<AdminDashboardScreen> with SingleTickerProviderStateMixin {
  late TabController _tabController;
  late IO.Socket _socket;

  List<HotspotDevice> _devices = [];
  List<SystemLog> _logs = [];
  bool _isLoading = false;
  String _searchQuery = '';
  String _filterStatus = 'ALL'; // ALL, ONLINE, OFFLINE

  int _totalDevices = 0;
  int _activeDevices = 0;
  int _acceptanceRate = 0;

  final String _apiBase = 'http://localhost:8080';

  @override
  void initState() {
    super.initState();
    _tabController = TabController(length: 3, vsync: this);
    _initializeWebSocket();
    _fetchData();
  }

  // Socket.IO Real-Time Engine Integrations
  void _initializeWebSocket() {
    _socket = IO.io(_apiBase, IO.OptionBuilder()
      .setTransports(['websocket'])
      .disableAutoConnect()
      .build());

    _socket.connect();

    _socket.onConnect((_) {
      print('📡 Active Socket IO Channel opened.');
    });

    // Handle real-time WebSocket signals
    _socket.on('device_connected', (data) {
      _showSnack('Device Connected: ${data['name'] ?? 'New Device'}');
      _fetchData();
    });

    _socket.on('device_disconnected', (_) => _fetchData());
    _socket.on('permission_updated', (_) => _fetchData());

    _socket.on('activity_log', (data) {
      setState(() {
        _logs.insert(0, SystemLog.fromJson(data));
      });
    });
  }

  Future<void> _fetchData() async {
    if (_isLoading) return;
    setState(() => _isLoading = true);

    try {
      // 1. Fetch devices list
      final devResponse = await http.get(Uri.parse('$_apiBase/devices'));
      if (devResponse.statusCode == 200) {
        final List<dynamic> body = json.decode(devResponse.body);
        _devices = body.map((item) => HotspotDevice.fromJson(item)).toList();
      }

      // 2. Fetch metrics
      final statsResponse = await http.get(Uri.parse('$_apiBase/stats'));
      if (statsResponse.statusCode == 200) {
        final Map<String, dynamic> stats = json.decode(statsResponse.body)['metrics'];
        _totalDevices = stats['totalDevices'] ?? 0;
        _activeDevices = stats['activeDevices'] ?? 0;
        _acceptanceRate = stats['permissionAcceptanceRate'] ?? 0;
      }
    } catch (e) {
      print('HTTP Fetch issue: $e');
    } finally {
      setState(() => _isLoading = false);
    }
  }

  void _showSnack(String msg) {
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(content: Text(msg), duration: const Duration(seconds: 3)),
    );
  }

  @override
  void dispose() {
    _tabController.dispose();
    _socket.disconnect();
    _socket.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: const TotalDiagnosticsTitle(),
        bottom: TabBar(
          controller: _tabController,
          tabs: const [
            Tab(icon: Icon(Icons.dashboard_outlined), text: 'Dashboard'),
            Tab(icon: Icon(Icons.devices_outlined), text: 'Clients'),
            Tab(icon: Icon(Icons.text_snippet_outlined), text: 'Logs'),
          ],
        ),
      ),
      body: RefreshIndicator(
        onRefresh: _fetchData,
        child: TabBarView(
          controller: _tabController,
          children: [
            _buildDashboardTab(),
            _buildClientsTab(),
            _buildLogsTab(),
          ],
        ),
      ),
    );
  }

  // 1. DASHBOARD COMPONENT
  Widget _buildDashboardTab() {
    return SingleChildScrollView(
      physics: const AlwaysScrollableScrollPhysics(),
      padding: const EdgeInsets.all(16.0),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            gap: 12.0,
            children: [
              Expanded(
                child: MetricCard(
                  title: 'Leased Pools',
                  value: '$_totalDevices',
                  color: Colors.blue,
                ),
              ),
              Expanded(
                child: MetricCard(
                  title: 'Active Linkups',
                  value: '$_activeDevices',
                  color: Colors.green,
                ),
              ),
            ],
          ).wrapRowGap(12.0),
          const SizedBox(height: 16),
          ConsentProgressGaugeCard(rate: _acceptanceRate),
          const SizedBox(height: 16),
          const Text(
            'Recent Socket Streams',
            style: TextStyle(fontWeight: FontWeight.bold, fontSize: 16),
          ),
          const SizedBox(height: 8),
          _logs.isEmpty
            ? const EmptyPromptCard(text: 'No dynamic packet traffic tracked.')
            : ListView.builder(
                shrinkWrap: true,
                physics: const NeverScrollableScrollPhysics(),
                itemCount: _logs.length > 5 ? 5 : _logs.length,
                itemBuilder: (context, index) => LogTile(log: _logs[index]),
              ),
        ],
      ),
    );
  }

  // 2. CLIENTS HUB LIST
  Widget _buildClientsTab() {
    final filtered = _devices.where((d) {
      final matchesSearch = d.name.toLowerCase().contains(_searchQuery.toLowerCase()) ||
          d.ip.contains(_searchQuery) ||
          d.mac.contains(_searchQuery);
      final matchesType = _filterStatus == 'ALL' ||
          (_filterStatus == 'ONLINE' && d.status == 'ONLINE') ||
          (_filterStatus == 'OFFLINE' && d.status == 'OFFLINE');
      return matchesSearch && matchesType;
    }).toList();

    return Column(
      children: [
        Padding(
          padding: const EdgeInsets.all(12),
          child: Column(
            children: [
              TextField(
                decoration: const InputDecoration(
                  labelText: 'Filter leased subnet IP...',
                  prefixIcon: Icon(Icons.search),
                  border: OutlineInputBorder(borderRadius: BorderRadius.all(Radius.circular(12))),
                ),
                onChanged: (val) => setState(() => _searchQuery = val),
              ),
              const SizedBox(height: 8),
              Row(
                mainAxisAlignment: MainAxisAlignment.spaceAround,
                children: ['ALL', 'ONLINE', 'OFFLINE'].map((status) {
                  return FilterChip(
                    selected: _filterStatus == status,
                    label: Text(status),
                    onSelected: (selected) {
                      if (selected) setState(() => _filterStatus = status);
                    },
                  );
                }).toList(),
              )
            ],
          ),
        ),
        Expanded(
          child: filtered.isEmpty
              ? const Center(child: Text('No leased targets meet criteria.'))
              : ListView.builder(
                  itemCount: filtered.length,
                  itemBuilder: (context, index) {
                    final device = filtered[index];
                    return ListTile(
                      leading: CircleAvatar(
                        backgroundColor: device.status == 'ONLINE' ? Colors.green.withOpacity(0.15) : Colors.red.withOpacity(0.15),
                        child: Icon(Icons.smartphone, color: device.status == 'ONLINE' ? Colors.green : Colors.red),
                      ),
                      title: Text(device.name, style: const TextStyle(fontWeight: FontWeight.bold)),
                      subtitle: Text('${device.ip} • MAC: ${device.mac}'),
                      trailing: Text('${device.dataUsageMb.toStringAsFixed(1)} MB', style: const TextStyle(fontWeight: FontWeight.bold)),
                      onTap: () => _openDeviceDetail(device),
                    );
                  },
                ),
        )
      ],
    );
  }

  // 3. SECURE LOGGER TIMELINE VIEW
  Widget _buildLogsTab() {
    return _logs.isEmpty
        ? const Center(child: Text('Active auditing telemetry log terminal is vacant.'))
        : ListView.builder(
            itemCount: _logs.length,
            itemBuilder: (context, index) => LogTile(log: _logs[index]),
          );
  }

  void _openDeviceDetail(HotspotDevice device) {
    showModalBottomSheet(
      context: context,
      isScrollControlled: true,
      builder: (context) => DraggableScrollableSheet(
        initialChildSize: 0.6,
        maxChildSize: 0.9,
        builder: (context, scrollController) => Container(
          padding: const EdgeInsets.all(20),
          decoration: const BoxDecoration(
            color: Colors.blackDE,
            borderRadius: BorderRadius.vertical(top: Radius.circular(20)),
          ),
          child: ListView(
            controller: scrollController,
            children: [
              Row(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                children: [
                  Text(device.name, style: const TextStyle(fontSize: 22, fontWeight: FontWeight.bold)),
                  Chip(
                    label: Text(device.status),
                    backgroundColor: device.status == 'ONLINE' ? Colors.green : Colors.grey,
                  )
                ],
              ),
              const Divider(),
              ListTile(title: const Text('DHCP IP Address'), subtitle: Text(device.ip)),
              ListTile(title: const Text('Subnet MAC Address'), subtitle: Text(device.mac)),
              ListTile(title: const Text('Browser Metadata Signature'), subtitle: Text(device.userAgent)),
              ListTile(title: const Text('Aggregated Link Volume'), subtitle: Text('${device.dataUsageMb.toStringAsFixed(1)} MB')),
            ],
          ),
        ),
      ),
    );
  }
}

// --- SEPARATE HELPER WIDGET COMPOSITES ---
class MetricCard extends StatelessWidget {
  final String title;
  final String value;
  final Color color;
  const MetricCard({required this.title, required this.value, required this.color, super.key});

  @override
  Widget build(BuildContext context) {
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16.0),
        child: Column(
          children: [
            Text(title, style: const TextStyle(fontSize: 12, color: Colors.grey)),
            const SizedBox(height: 8),
            Text(value, style: TextStyle(fontSize: 24, fontWeight: FontWeight.bold, color: color)),
          ],
        ),
      ),
    );
  }
}

class ConsentProgressGaugeCard extends StatelessWidget {
  final int rate;
  const ConsentProgressGaugeCard({required this.rate, super.key});

  @override
  Widget build(BuildContext context) {
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16.0),
        child: Row(
          children: [
            SizedBox(
              height: 60,
              width: 60,
              child: CircularProgressIndicator(
                value: rate / 100,
                strokeWidth: 8,
                backgroundColor: Colors.grey.withOpacity(0.2),
              ),
            ),
            const SizedBox(width: 16),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  const Text('Explicit Verification Consents', style: TextStyle(fontWeight: FontWeight.bold, fontSize: 15)),
                  const SizedBox(height: 4),
                  Text('$rate% of connected hotspot targets resolved privacy consent successfully.', style: const TextStyle(fontSize: 12, color: Colors.grey)),
                ],
              ),
            )
          ],
        ),
      ),
    );
  }
}

class EmptyPromptCard extends StatelessWidget {
  final String text;
  const EmptyPromptCard({required this.text, super.key});

  @override
  Widget build(BuildContext context) {
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(30),
      child: Center(
        child: Text(text, style: const TextStyle(color: Colors.grey, fontSize: 13)),
      ),
    );
  }
}

class LogTile extends StatelessWidget {
  final SystemLog log;
  const LogTile({required this.log, super.key});

  @override
  Widget build(BuildContext context) {
    return Card(
      margin: const EdgeInsets.symmetric(vertical: 4),
      color: Colors.white.withOpacity(0.04),
      child: ListTile(
        title: Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            Text(log.deviceName, style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 13)),
            Text(log.event, style: TextStyle(color: _getEventColor(log.event), fontSize: 11, fontWeight: FontWeight.bold)),
          ],
        ),
        subtitle: Text(log.details, style: const TextStyle(fontSize: 11)),
      ),
    );
  }

  Color _getEventColor(String ev) {
    switch (ev) {
      case 'CONNECTED': return Colors.green;
      case 'DISCONNECTED': return Colors.red;
      case 'PERMISSION_SET': return Colors.purple;
      default: return Colors.orange;
    }
  }
}

class TotalDiagnosticsTitle extends StatelessWidget implements PreferredSizeWidget {
  const TotalDiagnosticsTitle({super.key});

  @override
  Widget build(BuildContext context) {
    return const Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text('Smart Hotspot Sockets', style: TextStyle(fontWeight: FontWeight.bold)),
        Text('Real-Time Captive Portal Controller', style: TextStyle(fontSize: 11, color: Colors.blue)),
      ],
    );
  }

  @override
  Size get preferredSize => const Size.fromHeight(40);
}

extension RowGap on Row {
  Row wrapRowGap(double width) {
    return Row(
      mainAxisAlignment: mainAxisAlignment,
      crossAxisAlignment: crossAxisAlignment,
      children: children.expand((w) => [w, SizedBox(width: width)]).toList()..removeLast(),
    );
  }
}
