# Changelog
- Fixed notifications triggering for own messages
- Added onboarding screen for username and emoji
- Added stop button to persistent service notification
- Updated 'Physical Active' status indicator to reflect actual broadcast state
# Changelog
- Replaced E2EE string text field with an interactive haptic-feedback tuning wheel to simulate radio frequency selection.
# Changelog
- Removed 'Simulate Incoming Request' button and cleaned up contact roster controls.
# Changelog
- Added Gradle caching to GitHub Actions build workflow using setup-gradle@v4.
# Changelog
- Implemented chunked data transmission in BluetoothMeshEngine for reliable BLE GATT communication.
- Enabled full voice messaging capabilities across physical mesh networking by streaming encoded audio packets.
# Changelog
- Added LongPress haptic feedback to start and stop recording voice messages.
- Increased frequency tuning wheel sensitivity for easier sliding.
# Changelog
- Broadcasts current frequency in BLE Manufacturer Data to show real-time peers connected to the same frequency.
- Debounced BLE engine restarts when tuning frequency to improve stability and eliminate rapid system resource allocation (ashmem) errors.
- Fixed frequency wheel state jumping while dragging by using local state decoupling.
- Database migrated to version 4 to support frequency-aware peer tracking.
# Changelog
- Actually implemented Mesh Relaying to deduplicate incoming messages and relay them to all peers in range, establishing a true multi-hop mesh network.
# Changelog
- Fixed Bluetooth BLE Advertising failures on older/tablet devices by optimizing payload into Service Data and using a 16-bit UUID.
- Fixed Voice/Text messages failing to send by dynamically adjusting chunk sizes based on the per-device negotiated GATT MTU.
# Changelog
- Moved custom payload into Scan Response Data to prevent device-specific advertisement truncation (fixes phone not seeing tablet).
