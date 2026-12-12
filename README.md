# QEVIN 💬

### Quiet. Every Voice. In. Network.

**A modern, privacy-focused personal messaging application built to make communication simple, meaningful and secure.**

<p align="center">   <img src="docs/images/screenshots/qevin-banner.png" alt="QEVIN Banner" width="100%" /> </p>

<p align="center">   <strong>Connect privately. Communicate freely. Stay connected.</strong> </p>

---

## 📱 About QEVIN

**QEVIN** is a next-generation personal messaging application designed around simplicity, privacy and a clean user experience.

The goal is to create a communication platform where users can connect with people, exchange messages, share moments and communicate without unnecessary complexity.

QEVIN focuses on a minimal interface, thoughtful interactions, modern Android development practices and privacy-conscious design.

Unlike traditional messaging interfaces, QEVIN aims to establish its own visual identity through a distinctive dark interface, midnight navy backgrounds, soft lavender accents and carefully designed UI components.

### ✨ Brand Identity

| Element           | Description                          |
| ----------------- | ------------------------------------ |
| App Name          | QEVIN                                |
| Full Form         | Quiet. Every Voice. In. Network.     |
| Category          | Personal Messaging                   |
| Platform          | Android                              |
| Primary Theme     | Dark / Midnight                      |
| Accent Color      | Lavender / Violet                    |
| Design Philosophy | Minimal, Elegant and Privacy-focused |

---

## 🎨 Design Philosophy

QEVIN follows a custom design language developed specifically for the application.

### Color Palette

| Color           | Hex Code  | Usage                  |
| --------------- | --------- | ---------------------- |
| Midnight Navy   | `#05051F` | Primary background     |
| Deep Navy       | `#0B0B2E` | Secondary background   |
| Soft Lavender   | `#B9A5FF` | Primary accent         |
| Electric Violet | `#713BFF` | Buttons and highlights |
| Soft White      | `#F5F3FF` | Primary text           |
| Muted Lavender  | `#A9A2C7` | Secondary text         |

### Design Principles

- Minimal and distraction-free interface.
- Consistent spacing and typography.
- Smooth transitions and meaningful animations.
- Custom-designed components.
- Dark-first visual experience.
- Clear visual hierarchy.
- Consistent UI across all application screens.

---

## 🚦 Implementation Status

**Legend**

| Mark | Meaning |
| ---- | ------- |
| ✅ | Implemented and verified on a device |
| 🟡 | Implemented, awaiting full device testing |
| 🚧 | Planned, not started |

### Overall progress

| Phase | Area | Status |
| ----- | ---- | ------ |
| 1 | Authentication and user profile | ✅ |
| 2 | Home, live conversations, presence, unread badges | ✅ |
| 3 | Chats, Groups and Calls tabs with live data | ✅ |
| 4 | User discovery (search users, contacts, people) | 🟡 |
| 5 | Messaging: groups, receipts, history, offline sending | 🟡 |
| 6 | Media sharing | 🚧 |
| 7 | Voice and video calling | 🚧 |
| 8 | Push notifications, privacy controls, release | 🚧 |

### What works today

#### 1. Authentication and account management
- ✅ Splash, onboarding, login and registration.
- ✅ Session restore (existing session opens Home directly).
- ✅ User profile screen and logout.
- ✅ Profile document created automatically if missing.

#### 2. Home dashboard
- ✅ Chats, Groups and Calls tabs backed by live Firestore data.
- ✅ Conversations sorted by latest activity.
- ✅ Unread message badges (`99+` above 99).
- ✅ Online indicators for direct chats (Realtime Database presence).
- ✅ Loading, empty, error and offline states for every tab.
- ✅ Correct data after switching accounts.

#### 3. Personal and group messaging
- ✅ One-to-one conversations with deterministic IDs (no duplicate chats).
- ✅ Real-time messages with the newest 50 live.
- ✅ Real conversation header (name, photo, online status or member count).
- ✅ Mark-as-read when a conversation is opened.
- 🟡 Read receipts: sending (clock), sent (✓) and read (✓✓).
- 🟡 Date separators (Today, Yesterday, weekday, date).
- 🟡 Older messages load in pages of 50 while scrolling up.
- 🟡 Group creation (3 to 50 members).
- 🟡 Group messaging with sender names on received messages.
- 🟡 Group info: member list, rename (creator only), leave group.

#### 4. Reliable sending
- 🟡 Messages are saved locally first (Room), then sent in order.
- 🟡 Automatic retry with backoff and on reconnect.
- 🟡 Messages are never duplicated, even after a crash mid-send.
- 🟡 Tap-to-retry or discard for messages the server rejects.
- 🟡 Background sending with WorkManager when the app is closed.

#### 5. Contacts and discovery
- 🟡 New Chat: search by name, `@username` or full phone number.
- 🟡 People: everyone you chat with, with live online status and filter.
- 🟡 Contact sync: matches phone contacts to QEVIN accounts. Registered contacts open a chat, others get an **Invite** button.

#### 6. Calls
- ✅ Call history list (incoming, outgoing, missed, audio/video, duration).
- 🚧 Making and receiving real voice or video calls.

### Not implemented yet
- 🚧 Typing indicators
- 🚧 Delete message
- 🚧 Image, video, voice and document sharing
- 🚧 Group photos, adding or removing members, admin roles
- 🚧 "Delivered" status and push notifications
- 🚧 Voice and video calling
- 🚧 Block and report users, profile visibility controls

---

## 📸 Application Screenshots

> Screenshots live in `docs/images/screenshots/`. Until a file is added, GitHub shows its alt text instead of an image. See **How to add screenshots** below.

### Getting started

<table>
  <tr>
    <td align="center"><img src="docs/images/screenshots/01-splash.png" alt="Splash" width="200" /><br/><b>Splash</b></td>
    <td align="center"><img src="docs/images/screenshots/02-onboarding.png" alt="Onboarding" width="200" /><br/><b>Onboarding</b></td>
    <td align="center"><img src="docs/images/screenshots/03-login.png" alt="Login" width="200" /><br/><b>Login</b></td>
    <td align="center"><img src="docs/images/screenshots/04-register.png" alt="Registration" width="200" /><br/><b>Registration</b></td>
  </tr>
</table>

### Home

<table>
  <tr>
    <td align="center"><img src="docs/images/screenshots/05-home-chats.png" alt="Home - Chats" width="200" /><br/><b>Chats</b></td>
    <td align="center"><img src="docs/images/screenshots/06-home-groups.png" alt="Home - Groups" width="200" /><br/><b>Groups</b></td>
    <td align="center"><img src="docs/images/screenshots/07-home-calls.png" alt="Home - Calls" width="200" /><br/><b>Calls</b></td>
    <td align="center"><img src="docs/images/screenshots/08-home-empty.png" alt="Empty state" width="200" /><br/><b>Empty state</b></td>
  </tr>
</table>

### Messaging

<table>
  <tr>
    <td align="center"><img src="docs/images/screenshots/09-conversation.png" alt="Conversation" width="200" /><br/><b>Conversation</b></td>
    <td align="center"><img src="docs/images/screenshots/10-conversation-receipts.png" alt="Read receipts and date separators" width="200" /><br/><b>Receipts and dates</b></td>
    <td align="center"><img src="docs/images/screenshots/11-conversation-not-sent.png" alt="Message waiting or not sent" width="200" /><br/><b>Offline sending</b></td>
    <td align="center"><img src="docs/images/screenshots/12-group-conversation.png" alt="Group conversation" width="200" /><br/><b>Group chat</b></td>
  </tr>
</table>

### People and groups

<table>
  <tr>
    <td align="center"><img src="docs/images/screenshots/13-new-chat.png" alt="New chat search" width="200" /><br/><b>New chat</b></td>
    <td align="center"><img src="docs/images/screenshots/14-new-group.png" alt="New group" width="200" /><br/><b>New group</b></td>
    <td align="center"><img src="docs/images/screenshots/15-group-info.png" alt="Group info" width="200" /><br/><b>Group info</b></td>
    <td align="center"><img src="docs/images/screenshots/16-people.png" alt="People" width="200" /><br/><b>People</b></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/images/screenshots/17-contact-sync.png" alt="Contact sync and invite" width="200" /><br/><b>Contact sync</b></td>
    <td align="center"><img src="docs/images/screenshots/18-calls-screen.png" alt="Call history" width="200" /><br/><b>Call history</b></td>
    <td align="center"><img src="docs/images/screenshots/19-profile.png" alt="User profile" width="200" /><br/><b>Profile</b></td>
    <td align="center"><img src="docs/images/screenshots/20-settings.png" alt="Settings" width="200" /><br/><b>Settings</b></td>
  </tr>
</table>

---

## 🚀 Feature Roadmap

QEVIN is being developed with the following feature roadmap.

### 1. Authentication & Account Management

- [x] User registration.
- [x] Secure login.
- [x] Logout functionality.
- [x] User profile management.
- [x] Profile photo support.
- [x] Account settings.

### 2. Personal Messaging

- [x] One-to-one conversations.
- [x] Real-time message delivery.
- [x] Message timestamps.
- [x] Read indicators (sending, sent, read).
- [ ] "Delivered" indicator (needs push notifications).
- [x] Conversation history with paging.
- [x] Unread message indicators.
- [x] Offline sending with automatic retry.
- [ ] Typing indicators.
- [ ] Delete message.

### 3. Contacts & Connections

- [x] Contact discovery from the phone's address book.
- [x] Search users.
- [x] Start new conversations.
- [x] Invite contacts who are not on QEVIN.
- [x] Online status.
- [ ] Last-seen status.
- [ ] Manage personal connections (favourites, blocking).

### 4. Media Sharing

- [ ] Image sharing.
- [ ] Video sharing.
- [ ] Document attachments.
- [ ] Media preview.
- [ ] Shared media history.

### 5. Voice & Video Communication

- [x] Call history.
- [ ] Voice calling.
- [ ] Video calling.
- [ ] Incoming call notifications.
- [ ] Call controls.

### 6. Groups & Community

- [x] Create group conversations.
- [x] Group messaging.
- [x] Group profile: rename and leave.
- [ ] Group photo.
- [ ] Add and remove participants.
- [ ] Group notifications.

### 7. Privacy & Security

- [x] Secure authentication (Firebase Authentication).
- [x] Server-side access rules for every collection.
- [ ] Session management.
- [ ] Block and report users.
- [ ] Control profile visibility and read receipts.
- [ ] Secure communication architecture review.

**Note:** End-to-end encryption and other security mechanisms must be implemented and independently validated before QEVIN can claim end-to-end encrypted communication. Messages are currently protected by authentication and Firestore security rules, not end-to-end encryption.

---

## 🛠️ Technology Stack

| Technology                  | Purpose                                      |
| --------------------------- | -------------------------------------------- |
| Kotlin                      | Primary programming language                 |
| Jetpack Compose             | Modern declarative UI                        |
| Material 3                  | UI components and foundations                |
| Navigation Compose          | Screen navigation                            |
| Android Studio              | Development environment                      |
| Kotlin Coroutines / Flow    | Asynchronous operations                      |
| StateFlow                   | Reactive state management                    |
| MVVM                        | Presentation architecture                    |
| Clean Architecture          | Separation of concerns                       |
| Hilt + KSP                  | Dependency injection                         |
| Firebase Authentication     | Sign-in and sessions                         |
| Cloud Firestore             | Conversations, messages, profiles, calls     |
| Firebase Realtime Database  | Online presence                              |
| Room                        | Local outbox for unsent messages             |
| WorkManager                 | Sending queued messages in the background    |
| Coil                        | Image loading                                |
| Gradle Kotlin DSL           | Build configuration                          |
| Git & GitHub                | Version control                              |

**Target:** Android (`minSdk 36`, `targetSdk 36`).

---

## 🏗️ Architecture

QEVIN follows MVVM with Clean Architecture principles to keep the codebase scalable and maintainable.

```text
┌───────────────────────────────┐
│        Presentation           │
│                               │
│  Jetpack Compose Screens      │
│  ViewModels                   │
│  UI State / UI Events         │
└───────────────┬───────────────┘
                │
┌───────────────▼───────────────┐
│           Domain              │
│                               │
│  Models                       │
│  Repository Interfaces        │
└───────────────┬───────────────┘
                │
┌───────────────▼───────────────┐
│            Data               │
│                               │
│  Repository Implementations   │
│  Firestore / Realtime Data    │
│  Sources, Document Mappers    │
│  Room Outbox + Sender         │
└───────────────┬───────────────┘
                │
┌───────────────▼───────────────┐
│       External Services       │
│                               │
│  Firebase Auth / Firestore /  │
│  Realtime Database            │
└───────────────────────────────┘
```

ViewModels talk to repository interfaces directly. Separate use-case classes are not used yet.

### How messaging works

```text
Write a message
      │
      ▼
 Saved in local Room outbox ──► shown immediately with a clock icon
      │
      ▼
 OutboxProcessor sends in order  (also runs from WorkManager when the app is closed)
      │
      ▼
 Firestore transaction:
   message document + conversation summary + unread counts
      │
      ▼
 Live listener confirms it ──► clock becomes ✓, then ✓✓ once read
```

The Firestore message ID is the same as the local ID, so a retry can never create a duplicate message.

### Architecture benefits

- Separation of responsibilities.
- Better testability.
- Reusable business logic.
- Easier maintenance.
- Scalable feature development.
- Improved state management.

---

## 🗄️ Data Model

| Location | Purpose |
| -------- | ------- |
| `users/{uid}` | Public profile (name, username, photo, phone) |
| `usernames/{username}` | Username reservation |
| `conversations/{id}` | Direct and group conversations, unread counts, read times |
| `conversations/{id}/messages/{messageId}` | Messages |
| `users/{uid}/callHistory/{callId}` | Per-user call history (read-only for the app) |
| Realtime Database `presence/{uid}` | Online or offline |

Direct conversation IDs are the two user IDs, sorted and joined with `_`, so the same two people always share one chat.

---

## 📂 Project Structure

```text
QEVIN/
│
├── app/
│   └── src/
│       └── main/
│           ├── java/com/example/qevin/
│           │   │
│           │   ├── core/
│           │   │   └── designsystem/        # QevinColors and shared styling
│           │   │
│           │   ├── domain/
│           │   │   ├── model/               # Conversation, Message, CallHistory, ...
│           │   │   └── repository/          # Repository interfaces
│           │   │
│           │   ├── data/
│           │   │   ├── remote/              # Firestore data sources
│           │   │   │   └── model/           # Firestore documents and mappers
│           │   │   ├── repository/          # Repository implementations
│           │   │   └── outbox/              # Room outbox, sender, WorkManager
│           │   │
│           │   ├── di/                      # Hilt modules
│           │   │
│           │   ├── presentation/
│           │   │   ├── splash/ onboarding/ auth screens
│           │   │   ├── home/                # Chats, Groups, Calls tabs
│           │   │   ├── conversation/        # Chat and New Chat
│           │   │   ├── group/               # New Group and Group info
│           │   │   ├── people/
│           │   │   ├── search/              # Contact sync and invite
│           │   │   ├── calls/
│           │   │   ├── profile/ settings/
│           │   │   └── navigation/          # Navigation graph and routes
│           │   │
│           │   └── MainActivity.kt
│           │
│           └── res/
│
├── docs/
│   └── images/
│       ├── qevin-banner.png
│       └── screenshots/                     # UI screenshots shown in this README
│
├── firestore.rules                          # Firestore security rules
├── gradle/
├── build.gradle.kts
├── settings.gradle.kts
└── README.md
```

*Adjust folder names above if your repository differs.*

---

## ⚙️ Getting Started

Follow these instructions to run QEVIN locally.

### Prerequisites

- Android Studio.
- Android SDK (the project targets API 36).
- JDK 17.
- Git.
- An Android emulator or a physical Android device.
- A Firebase project (see below).

### 1. Clone the Repository

```bash
git clone https://github.com/YOUR_USERNAME/QEVIN.git
```

### 2. Open the Project

Open the cloned project in Android Studio and wait for Gradle synchronization to complete.

### 3. Set up Firebase

QEVIN needs its own Firebase project. The configuration file is not included in the repository.

1. Create a project in the [Firebase console](https://console.firebase.google.com/).
2. Add an Android app with the package name `com.example.qevin`.
3. Download `google-services.json` and place it in the `app/` folder.
4. Enable **Authentication** (the sign-in methods the app uses).
5. Create a **Cloud Firestore** database and publish the rules from `firestore.rules`.
6. Create a **Realtime Database** (used only for online presence).

Never commit `google-services.json` or any credentials to a public repository.

### 4. Build the Application

On Windows:

```bash
gradlew.bat assembleDebug
```

On macOS/Linux:

```bash
./gradlew assembleDebug
```

### 5. Run the Application

Select an emulator or connect a device and click **Run** in Android Studio.

### Testing messaging

Messaging needs two accounts. Sign in on two devices or emulators, search for the other user in **New Chat**, and send a message.

---

## 🔐 Privacy & Security

Privacy is one of the core principles behind QEVIN.

### Implemented

- Account authentication through Firebase Authentication.
- Firestore security rules on every collection:
  - only conversation participants can read a conversation or its messages;
  - direct chat IDs cannot be forged;
  - a member can only clear their own unread count, record their own read time, or remove only themselves from a group;
  - only a group's creator can rename it, and group membership cannot be edited by clients;
  - messages cannot be edited or deleted by clients;
  - call history is readable only by its owner and not writable by the app.
- Contact sync reads phone numbers on the device, compares them against registered numbers, and does not store the address book.

### Known gaps

- Messages are **not** end-to-end encrypted.
- Without server-side code, a member can still tamper with the preview text of the last message or other members' unread badges. Closing this needs Cloud Functions.
- Any signed-in user can read profile documents, which allows looking users up by number.
- Read receipts cannot be turned off yet.
- Contact sync must be covered by a privacy policy and the Google Play data-safety form before release.

Security features will be documented as they are implemented and verified.

---

## ⚠️ Known Limitations

- Only text messages are supported.
- Group membership cannot change after creation, and there are no admin roles.
- Search by name matches from the start of the name only.
- Queued messages are not sent after the app is force-stopped from system settings.
- Call history is display-only. Real calling is not implemented.
- Profile names and photos refresh when a screen is reopened, not instantly.

---

## 🗺️ Development Roadmap

- [x] Initial Android project setup.
- [x] QEVIN brand identity and design system.
- [x] Splash, onboarding, login and registration.
- [x] User profile and settings.
- [x] Firebase backend integration.
- [x] User authentication.
- [x] Main messaging dashboard (Chats, Groups, Calls).
- [x] Real-time personal messaging.
- [x] Group conversations.
- [x] Contact discovery and invitations.
- [x] Reliable offline sending.
- [ ] Typing indicators and message deletion.
- [ ] Media sharing.
- [ ] Push notifications.
- [ ] Voice and video calls.
- [ ] Privacy and security enhancements.
- [ ] Testing and performance optimization.
- [ ] Google Play Store release.

---

## 🤝 Contributing

Contributions, suggestions and feedback are welcome.

If you would like to contribute:

1. Fork the repository.
2. Create a feature branch.

```bash
git checkout -b feature/your-feature-name
```

3. Implement your changes.
4. Commit your changes.

```bash
git commit -m "feat: add your feature"
```

5. Push your branch.

```bash
git push origin feature/your-feature-name
```

6. Open a Pull Request.

Please keep code readable, follow the existing architecture and maintain consistency with the QEVIN design system.

---

## 📌 Project Status

**QEVIN is currently under active development.**

Authentication, the home dashboard, live messaging, groups, contact discovery and reliable offline sending are built. Items marked 🟡 above are implemented but still being tested on devices.

Features listed in the roadmap should not be considered production-ready until their implementation and testing are complete.

---

## 👨‍💻 Developer

**QEVIN** is an independent Android application project.

Developed with a focus on modern Android technologies, clean architecture, thoughtful UI design and privacy-conscious communication.

---

## 📄 License

The licensing terms for QEVIN have not yet been finalized.

Until a license is added to this repository, all rights are reserved by the project owner. Please contact the owner before redistributing or commercially using the project.

---

<p align="center">   <strong>QEVIN</strong>   <br/>   <em>Quiet. Every Voice. In. Network.</em>   <br/><br/>   A quieter, more thoughtful way to stay connected. </p>
