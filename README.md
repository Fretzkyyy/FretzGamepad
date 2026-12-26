# 🎮 Fretz Gamepad

### Turn your Android device into a gamepad for your Windows PC.

Fretz Gamepad is an independently developed Android-to-Windows gamepad project. It aims to provide a customizable virtual controller experience, allowing users to control PC games through an Android device.

The project consists of two main components: an Android application and a Windows receiver.

---

## 📸 About the Project

Fretz Gamepad is designed around a simple idea: use the device you already own as a controller for your PC.

The project focuses on:
- Virtual gamepad controls.
- Customizable controller layouts.
- Analog joystick customization.
- Android-to-Windows communication.
- USB and Wi-Fi connectivity components.

---

## ✨ Features

### 🎮 Virtual Gamepad
- Touch-based controller interface.
- Customizable button layout.
- Multiple simultaneous touch inputs.
- Analog joystick controls.

### 🕹️ Analog Stick Modes
Fretz Gamepad includes two analog stick interaction modes:

- **Static Mode:** The joystick base stays in a fixed position.
- **Dynamic (Floating) Mode:** The joystick base appears at the user's touch position.

Static mode is the default.

### 💻 Windows Receiver
A dedicated Windows application receives controller communication from the Android application.

### 📡 Connectivity
The project includes USB and Wi-Fi communication components.

Actual connection requirements and compatibility depend on the implementation and configuration.

---

## 📁 Project Structure

```text
FretzGamepad/
│
├── Gamepad/
│   ├── app/
│   ├── gradle/
│   ├── build.gradle.kts
│   ├── gradle.properties
│   └── settings.gradle.kts
│
└── Receiver/
    ├── Program.cs
    └── FretzReceiver.csproj
```

### Components

| Directory | Description |
|---|---|
| `Gamepad/` | Android application source code |
| `Receiver/` | Windows receiver source code |

---

## 🛠️ Technologies

| Technology | Purpose |
|---|---|
| Kotlin | Android application development |
| Jetpack Compose | Android user interface |
| C# | Windows receiver |
| .NET | Receiver development |
| Gradle | Android build system |
| Git | Version control |

---

## 🚀 Getting Started

There are two ways to explore this project:

1. Build the application yourself.
2. Explore and contribute to the source code.

### 1. Requirements

**For Android development:**
- Android Studio.
- Android SDK.
- JDK compatible with the project's Gradle configuration.

**For Windows receiver development:**
- Windows PC.
- Compatible .NET SDK.
- Visual Studio or another compatible C# development environment.

### 2. Clone the Repository

Open a terminal and execute:

```bash
git clone https://github.com/Fretzkyyy/FretzGamepad.git
```

Enter the project directory:

```bash
cd FretzGamepad
```

### 3. Build the Android Application

Open the `Gamepad` directory in Android Studio.

Allow Gradle to synchronize the project.

You can also build from the terminal on Windows:

```powershell
cd Gamepad
.\gradlew.bat assembleDebug
```

### 4. Build the Windows Receiver

Navigate to the receiver directory:

```powershell
cd Receiver
```

Build the project:

```powershell
dotnet build
```

The generated application files will be placed in the build output directory.

---

## 🎯 Configuration

Fretz Gamepad is designed to provide configurable controller behavior.

The Android application includes customizable layout functionality and analog stick modes.

Further configuration and connection instructions will be documented as the project develops.

---

## 🧪 Development Status

Fretz Gamepad is an independently developed project.

Its source code is publicly available for inspection and development.

Features, compatibility, and setup procedures may change as development continues.

**Note:** This repository is a source-code release, not a guarantee of a ready-to-use installer or fully configured application.

---

## 🐛 Issues & Troubleshooting

If you encounter a problem:

1. Check that you are using the appropriate development tools.
2. Verify that the Android project has synchronized successfully.
3. Check the Windows receiver build output for errors.
4. Review existing GitHub Issues.
5. Open a new issue with a description of the problem and relevant error messages.

Please avoid including passwords, private keys, or other sensitive information in issue reports.

---

## 🤝 Contributions

Contributions, suggestions, and bug reports are welcome.

If you want to contribute:

1. Fork this repository.
2. Create a new branch for your changes.
3. Implement and test your changes.
4. Submit a Pull Request describing your improvements.

Please keep contributions focused and provide enough information for changes to be reviewed.

---

## 👨‍💻 Developer

**Created and maintained by Fretzkyyy.**

GitHub: [@Fretzkyyy](https://github.com/Fretzkyyy)

Repository: [FretzGamepad](https://github.com/Fretzkyyy/FretzGamepad)

---

## 📜 License

Fretz Gamepad is licensed under the MIT License.

You are free to use, modify, distribute, and build upon this project,
subject to the conditions of the MIT License.

See the [LICENSE](LICENSE) file for details.
