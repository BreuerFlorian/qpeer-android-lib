<p align="center">
  <img src="qpeer-logo.svg" alt="QPeer Logo" width="200" />
</p>

# QPeer Android Library

A Kotlin Android library for secure peer-to-peer communication with desktop devices using [libp2p](https://libp2p.io/). The phone scans a QR code displayed by the desktop to pair via a pre-shared key (PSK), then communicates over Noise-encrypted channels with automatic discovery and reconnection.

## Features

- **QR Code Pairing** — Scan a QR code from the desktop containing a PSK, bootstrap nodes, and relay addresses for one-step pairing
- **Noise XX Encryption** — All traffic is encrypted and mutually authenticated via the Noise XX handshake
- **PSK Authentication** — HMAC-SHA256 challenge-response ensures only paired devices can communicate
- **mDNS Discovery** — Zero-config peer discovery on local networks via libp2p mDNS with WiFi multicast lock
- **NAT Traversal** — Direct dial with circuit relay v2 fallback
- **Automatic Reconnection** — Exponential backoff reconnection with configurable attempts and intervals
- **Foreground Service** — Abstract `QPeerService` keeps the node alive in the background with guaranteed message delivery
- **Secure Storage** — Ed25519 identity keys and PSK stored encrypted via `EncryptedSharedPreferences` (AES-256-GCM backed by Android Keystore)
- **Peer Allowlist** — Only trusted PeerIDs can connect; first peer is auto-trusted
- **Key Rotation** — Long-term PSK rotation protocol between paired peers

## Requirements

- **Android API 26+** (Android 8.0 Oreo)
- **JVM target 17**

## Installation

### 1. Add repositories

In your project's `settings.gradle.kts`, add the required Maven repositories:

```kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
        // jvm-libp2p
        maven("https://dl.cloudsmith.io/public/libp2p/jvm-libp2p/maven/")
        // noise-java transitive dependency
        maven("https://artifacts.consensys.net/public/maven/maven/")
    }
}
```

### 2. Add the dependency

Add the library module to your project. If using it as a composite build (recommended):

```kotlin
// settings.gradle.kts
includeBuild("path/to/qpeer-android-lib") {
    dependencySubstitution {
        substitute(module("de.florian_breuer.qpeer:lib")).using(project(":lib"))
    }
}

// app/build.gradle.kts
dependencies {
    implementation("de.florian_breuer.qpeer:lib")
}
```

Or as a local module:

```kotlin
// settings.gradle.kts
include(":qpeer-lib")
project(":qpeer-lib").projectDir = file("path/to/qpeer-android-lib/lib")

// app/build.gradle.kts
dependencies {
    implementation(project(":qpeer-lib"))
}
```

### 3. Permissions

The library declares these permissions in its manifest (merged automatically):

```xml
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.CAMERA" />
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
<uses-permission android:name="android.permission.CHANGE_NETWORK_STATE" />
<uses-permission android:name="android.permission.CHANGE_WIFI_MULTICAST_STATE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
```

You must request `CAMERA` and `POST_NOTIFICATIONS` at runtime (Android 6.0+ / 13+).

## Quick Start

```kotlin
// Create and start the node
val qpeer = QPeer.create(context, QPeerConfig(
    bootstrapNodes = listOf("/ip4/1.2.3.4/tcp/4001/p2p/12D3KooW..."),
    enableMdns = true,
))
qpeer.start()

// Scan the desktop's QR code and join
val pin = qpeer.joinFromScannedPayload(scannedJsonString)
// Show `pin` for visual confirmation with the desktop

// Send messages
qpeer.send(peerId, "Hello!".toByteArray())

// Receive messages via Flow
qpeer.messages.collect { msg ->
    println("From ${msg.fromPeerId}: ${String(msg.data)}")
}

// Or via listener
qpeer.addListener(object : QPeerListener {
    override fun onMessageReceived(message: IncomingMessage) {
        println("Received: ${String(message.data)}")
    }
    override fun onPeerConnected(peer: PeerInfo) {
        println("Connected: ${peer.peerId}")
    }
})

// Cleanup
qpeer.stop()
```

## Configuration

```kotlin
QPeerConfig(
    listenPort = 0,                  // 0 = random available port
    listenAddress = "0.0.0.0",       // IP address to bind to
    bootstrapNodes = listOf(...),    // Bootstrap node multiaddrs (has sensible defaults)
    relayNode = "/ip4/.../p2p/...",  // Circuit relay node multiaddr
    enableMdns = true,               // mDNS local network discovery
    reconnectIntervalMs = 5_000L,    // Initial reconnect delay
    maxReconnectAttempts = 10,        // Max reconnect attempts
    debugLogging = false,            // Enable debug logging
)
```

## API Reference

### QPeer

| Method / Property | Description |
|---|---|
| `QPeer.create(context, config)` | Factory method. Uses application context internally. |
| `start()` | Start the libp2p node (suspend). |
| `stop()` | Stop the node and release resources. |
| `joinFromScannedPayload(json)` | Join from scanned QR data (suspend). Returns 4-digit PIN. |
| `joinFromPayload(payload)` | Join from a pre-parsed `PairingPayload` (suspend). Returns PIN. |
| `send(peerId, data)` | Send bytes to a peer (suspend). |
| `send(peerId, message)` | Send a string to a peer (suspend). |
| `broadcast(data)` | Send bytes to all connected peers (suspend). |
| `reconnect(peerId)` | Manually reconnect to a known peer (suspend). |
| `removePeer(peerId)` | Remove peer from allowlist and disconnect. |
| `state: StateFlow<QPeerState>` | Current node state. |
| `connectedPeers: StateFlow<List<PeerInfo>>` | Currently connected peers. |
| `allowedPeers: List<PeerInfo>` | All trusted peers. |
| `messages: SharedFlow<IncomingMessage>` | Incoming message stream. |
| `localPeerId: String` | This node's PeerID. |
| `isConnected: Boolean` | Whether connected to any peer. |
| `addListener(QPeerListener)` | Register a callback listener. |
| `removeListener(QPeerListener)` | Unregister a callback listener. |

### QPeerState

```
Stopped → Starting → Running ↔ Pairing
                   ↘ Error
```

- `Stopped` — Node is not running
- `Starting` — Node is initializing
- `Running` — Node is active and ready
- `Pairing` — Pairing handshake in progress
- `Error(cause)` — An error occurred

### QPeerListener

```kotlin
interface QPeerListener {
    fun onStateChanged(state: QPeerState) {}
    fun onPeerConnected(peer: PeerInfo) {}
    fun onPeerDisconnected(peer: PeerInfo) {}
    fun onMessageReceived(message: IncomingMessage) {}
    fun onPairingCodeAvailable(pin: String) {}
    fun onError(error: QPeerException) {}
}
```

All methods have default empty implementations — override only what you need.

### Data Classes

**PeerInfo** — `peerId: String`, `addresses: List<String>`, `connectedAt: Long`, `lastSeen: Long`

**IncomingMessage** — `fromPeerId: String`, `data: ByteArray`, `receivedAt: Long`

## Foreground Service

Use `QPeerService` to keep the P2P node alive when the app is in the background. This guarantees message delivery.

### 1. Subclass QPeerService

```kotlin
class MyP2PService : QPeerService() {

    override fun createConfig(): QPeerConfig = QPeerConfig(
        bootstrapNodes = listOf("/ip4/1.2.3.4/tcp/4001/p2p/12D3KooW..."),
    )

    override fun createNotification(): Notification {
        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setContentTitle("QPeer Connected")
            .setContentText("P2P connection active")
            .setSmallIcon(R.drawable.ic_notification)
            .build()
    }

    override fun onMessageReceived(message: IncomingMessage) {
        // Handle incoming messages — guaranteed delivery
    }

    override fun onPeerConnected(peer: PeerInfo) {
        // Update notification, etc.
    }
}
```

### 2. Declare in AndroidManifest.xml

```xml
<service
    android:name=".MyP2PService"
    android:foregroundServiceType="connectedDevice" />
```

### 3. Start the service

```kotlin
// Start as foreground service
val intent = Intent(this, MyP2PService::class.java)
ContextCompat.startForegroundService(this, intent)

// Or bind to access QPeer directly
val connection = object : ServiceConnection {
    override fun onServiceConnected(name: ComponentName, binder: IBinder) {
        val service = (binder as QPeerService.LocalBinder).service
        val qpeer = service.qpeer
        // Use qpeer to send messages, etc.
    }
    override fun onServiceDisconnected(name: ComponentName) {}
}
bindService(intent, connection, Context.BIND_AUTO_CREATE)

// Stop
val stopIntent = Intent(this, MyP2PService::class.java).apply {
    action = QPeerService.ACTION_STOP
}
startService(stopIntent)
```

### Service features

- **START_STICKY** — Android restarts the service if it's killed
- **Network monitoring** — Auto-reconnects when connectivity changes
- **Overridable callbacks** — `onNodeStarted()`, `onNodeStartFailed()`, `onNetworkAvailable()`, `onNetworkLost()`, plus all `QPeerListener` methods
- **Notification updates** — Call `updateNotification(notification)` to reflect connection status

## Error Handling

All errors are subclasses of `QPeerException`:

| Exception | When |
|---|---|
| `QrExpired` | Scanned QR code has expired |
| `QrInvalid` | QR code data is malformed |
| `QrVersionUnsupported` | QR version newer than supported |
| `PskRejected` | PSK challenge-response failed |
| `PeerNotFoundLocal` | Peer not found via mDNS |
| `PeerNotFoundDht` | Peer not found via bootstrap/DHT |
| `BootstrapUnreachable` | All bootstrap nodes unreachable |
| `PeerRejected` | Peer not in the allowlist |
| `ConnectionLost` | Connection to peer dropped |
| `HolePunchFailed` | Direct connection failed, using relay |
| `RelayFull` | Circuit relay has no slots |
| `NotStarted` | `start()` not called yet |
| `AlreadyStarted` | Node already running |
| `InternalError` | Unexpected internal error |

## Security Model

1. **QR Pairing** — The desktop generates a QR code containing a 32-byte PSK. The phone scans it and derives a 4-digit PIN for visual confirmation.
2. **Transport Encryption** — All connections use Noise XX for authenticated encryption. PeerIDs are verified during the handshake.
3. **PSK Authentication** — After the Noise handshake, an HMAC-SHA256 challenge-response using the shared PSK ensures both peers hold the same secret.
4. **Peer Allowlist** — Only PeerIDs that have been through the pairing process can connect. The first peer is auto-trusted on an empty allowlist.
5. **Secure Storage** — The Ed25519 private key and PSK are encrypted at rest using AES-256-GCM via `EncryptedSharedPreferences`, backed by the Android Keystore.

## Architecture

```
de.florian_breuer.qpeer
├── QPeer.kt                    # Main public API facade
├── QPeerConfig.kt              # Configuration data class
├── api/
│   ├── QPeerState.kt           # Node state sealed class
│   ├── QPeerListener.kt        # Callback interface
│   ├── QPeerException.kt       # Error types
│   ├── PeerInfo.kt             # Peer data class
│   └── IncomingMessage.kt      # Message data class
├── pairing/
│   ├── PairingPayload.kt       # QR JSON schema
│   └── QrCodeParser.kt         # QR JSON validation
├── identity/
│   ├── IdentityManager.kt      # Ed25519 keypair lifecycle
│   └── SecureKeyStore.kt       # EncryptedSharedPreferences wrapper
├── auth/
│   ├── PskAuthProtocol.kt      # HMAC challenge-response
│   └── PeerAllowlist.kt        # Trusted PeerID set
├── network/
│   ├── HostManager.kt          # libp2p host lifecycle
│   ├── ConnectionManager.kt    # Connection tracking & allowlist enforcement
│   ├── AuthProtocolHandler.kt  # /qpeer/auth/1.0.0 responder
│   ├── StreamHandler.kt        # /qpeer/msg/1.0.0 messaging protocol
│   ├── KeyRotationProtocol.kt  # /qpeer/key-rotate/1.0.0 codec
│   ├── KeyRotationHandler.kt   # /qpeer/key-rotate/1.0.0 responder
│   └── ReconnectionManager.kt  # Exponential backoff reconnection
├── discovery/
│   ├── MdnsDiscovery.kt        # libp2p mDNS with WiFi multicast lock
│   ├── BootstrapConnector.kt   # Bootstrap node dialing
│   └── DiscoveryManager.kt     # Discovery orchestration
├── nat/
│   └── NatManager.kt           # Direct dial + circuit relay fallback
├── storage/
│   ├── PeerStore.kt            # Persisted peer addresses
│   └── ConfigStore.kt          # Persisted bootstrap/relay config
├── service/
│   ├── QPeerService.kt         # Abstract foreground service
│   └── NetworkMonitor.kt       # Connectivity change listener
└── util/
    ├── CryptoUtils.kt          # PSK, hex, HMAC, PIN utilities
    └── Logger.kt               # Logging wrapper
```

## Testing

The library includes 164 unit tests covering all core components:

```bash
./gradlew :lib:testDebugUnitTest
```

Tests use JUnit 4, MockK for mocking, and kotlinx-coroutines-test for coroutine testing.

## License

This project is licensed under the [GNU General Public License v3.0](https://www.gnu.org/licenses/gpl-3.0.html).
