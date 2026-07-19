# MeshTalk // Secure Offline BLE Mesh Walkie-Talkie (or: How to Talk to People When the World Ends)

Look, if you’re reading this, you’re either lost in a forest, hiding from some post-apocalyptic swarm, or you’re a hipster who thinks cell towers are "corporate mind control." Either way, welcome to **MeshTalk**. It uses Bluetooth Low Energy (BLE) to link devices together into a self-healing mesh network. That means you can send text and voice messages completely offline, assuming your battery hasn't died because you forgot your portable charger.

---

## 🛠️ "Features" That Are Actually Useful (Surprisingly)

### 1. 🔐 End-to-End Encryption (Because Nosey Neighbors Are the Worst)
- **AES-128-CBC with Random IV**: All messages are scrambled on-device using AES-CBC encryption with a random 16-byte IV generated per-message and prepended to the ciphertext.
- **Zero-Plaintext-At-Rest**: We don't store plaintext decrypted payloads anywhere on-disk. Plaintext is only computed in-memory dynamically during view rendering and instantly discarded, meaning an attacker extracting the SQLite database file gets absolutely nothing.
- **Instant Ciphertext Scrambling**: Change your group passkey in settings, and boom—all past messages instantly turn back into unreadable junk until you type the correct password again. It's like having digital blinds you can pull down on your gossiping roommates.

### 2. 🔋 Low-Power mode (For when you're down to 3% and crying)
- **Runtime Optimization**: Toggling this mode shifts advertising and continuous scanning from a frantic "Please notice me!" loop to a lazy 5-second scan every minute. It claims to stretch your phone's battery from **14.5 hours up to 48.0 hours**. (Results may vary, especially if you spend all day playing with the flashing lights).
- **Throttled Inputs**: Microphone sample rates are chopped down to 16kHz mono. It sounds like you're talking through a tin can, but hey, you'll survive another night.

### 3. 🎨 Amethyst "Immersive UI" (Because if you're doomed, you might as well look cool)
- **Deep Obsidian Canvas**: A gorgeous dark-mode aesthetic (`#141218`) because looking at a bright white screen while hiding in the bushes is a great way to get spotted.
- **Lavender & Amber Highlights**: Glowing elements that make you feel like you're operating a billion-dollar military command center, even if you're just sitting on your couch eating cold cereal.
- **Concentric Wave Halos**: A giant Push-To-Talk button that pulses when you record voice, which is great for people with short attention spans.

### 4. 🗺️ Radar Mesh Topology Graph
- **Custom Vector Canvas HUD**: A pretty radar sweep that shows where your so-called "friends" are.
- **Hops & Link Quality**: Displays RSSI (signal strength) and routing hops (`Me -> Alice -> Bob`). If someone drops off the radar, it self-heals, unlike your real-life relationships.

### 5. 📇 Secured Contact Directory & Profile Management
- **Custom Profiles**: Create a custom username and pick an avatar emoji (like 🐺 or 🌲) to represent your rugged survivalist personality.
- **Private Profile**: Toggle private profile settings to hide your device from scans and sweeps by people you'd rather avoid.
- **Contact Requests**: Send contact requests to discovered BLE mesh nodes or manually add peers to your contact directory. Reject people you don't like; they can't message you without a saved connection.

### 6. 🔎 Message History Search (For proving you were right)
- **Local SQLite Store**: Powered by **Room Database**, everything you say (or get sent) is securely saved on your device.
- **Instant Keyword Search**: Type a few letters in the search bar of the active chat to instantly find where someone promised they'd bring the extra rations and then didn't. Filter by sender or keyword.

### 7. 🔋 Process Protection (Because Android loves to kill background tasks)
- **Battery Optimization Exemption**: Uses the `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` system intent to prompt the user to exclude the app from aggressive Android power management. This guarantees that your offline peer-to-peer walkie-talkie keeps advertising and listening in the background, rather than letting the OS silently put it out of its misery to save 0.02% battery.

---

## 🗄️ Under the Hood (For the Nerds)

- **UI Framework**: Android Jetpack Compose (Kotlin). No bulky XML, just pure modern declarative UI.
- **Local Database**: **Room** version 2 with customized SQLite entities for `ChatMessage`, `MeshPeer`, `MeshContact`, and `LocalProfile`.
- **Crypto Engine**: Java Cryptography Extension (JCE) executing AES-128-CBC with PKCS5Padding.
- **Radio Interface**: Android's standard `BluetoothLeScanner` and `BluetoothLeAdvertiser` APIs.
- **Audio Pipeline**: Built-on `MediaRecorder` (MPEG_4 / AAC) and `MediaPlayer`, backed by dynamic custom tone generators that inject authentic walkie-talkie squelch sounds at the end of every voice play.

---

## 📝 Data Wipe Protocol
If things get sketchy and you need to clear your tracks, tap the giant red **CLEAR ALL DATA** button in settings. It instantly nukes all chats, active peers, and contact lists from the device's secure Room DB. No recovery, no trace. Just like my dignity after a double shift at the diner.
