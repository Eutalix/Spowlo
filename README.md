<div align="center">
<img src="https://user-images.githubusercontent.com/60316747/219976475-6dd606b0-8cb8-4dee-8665-544ae4e08ff2.svg" alt="spotify" width="100" height="100"/>
</div>
<h1 align="center">Spowlo (Community Fork)</h1>
<div align="center">
  
A Spotify songs downloader powered by [spotDL](https://github.com/spotDL/spotify-downloader/) made with Jetpack Compose and Material You.

> **Note:** This is a community fork maintained by **SomeRedstone** and **Eutalix**, building upon the excellent work of BobbyESP.

[![Telegram Channel](https://img.shields.io/badge/Telegram-Spowlo-green?style=flat&logo=telegram)](https://t.me/spowlo_chatroom)
![GitHub all releases](https://img.shields.io/github/downloads/Eutalix/Spowlo/total?label=Downloads&logo=github)
![GitHub Repo stars](https://img.shields.io/github/stars/Eutalix/Spowlo?color=informational&label=Stars)
 
   ![GitHub code size in bytes](https://img.shields.io/github/languages/code-size/Eutalix/Spowlo?logo=github&logoColor=%23fff&style=for-the-badge)
  ![GitHub top language](https://img.shields.io/github/languages/top/Eutalix/Spowlo?style=for-the-badge)
</div>

## 👀 A new era
Spowlo is back, now as a joint effort between **SomeRedstone** and **Eutalix**.

The download pipeline no longer depends on Spotify's official Web API credentials. Metadata is fetched straight from Spotify's web player through a WebView and passed to spotDL, so downloads keep working even though the old shared keys were revoked.

## 📸 Screenshots

<div align="center">
<div>
<img src="https://user-images.githubusercontent.com/60316747/219976933-f0d72d37-2202-4eed-a152-50e3f346f322.jpg" width="30%" />
<img src="https://user-images.githubusercontent.com/60316747/219976935-01b6457e-8793-463c-8c31-0b2557b636c2.jpg" width="30%" />
<img src="https://user-images.githubusercontent.com/60316747/219976936-6bf56e67-8763-47cf-af8b-ce56ece4caa2.jpg" width="30%" />
</div>
</div>

## 🔮 Features

- Android, Linux and Windows support.
- Download from a Spotify link or a plain search query.
- Download full playlists, albums, and entire artist discographies in one go.
- Browse your Spotify library and homepage suggestions (yes, the exact suggestions from your home screen. Try it out, you'll be surprised).
- Embed cover art, metadata and synced lyrics into the downloaded files.
- Material You dynamic colour theming.

## ⬇️ Download

Spowlo runs on Android, Linux and Windows. Get the build for your platform from [GitHub releases](https://github.com/Eutalix/Spowlo/releases/latest).

**Android (arm64-v8a, x86_64)**

Use `Spowlo-*-arm64-v8a-release.apk`. Requires Android 8.0 or newer. There's also an x86_64 version, though there are no plans to maintain it long term.

<details>
<summary><b>Linux (x86_64)</b></summary>

Grab the `.deb`, `.rpm`, `.pkg.tar.zst` or `.AppImage`.

**Debian-based (Ubuntu, Mint, Pop!_OS, ...)**
```bash
sudo apt install python3 python3-venv ffmpeg
sudo apt install ./spowlo_*_amd64.deb
```

**Fedora**
```bash
sudo dnf install python3 ffmpeg
sudo dnf install ./spowlo-*.x86_64.rpm
```

**Arch-based (e.g. CachyOS)**
```bash
sudo pacman -S --needed python ffmpeg
sudo pacman -U ./spowlo-*.pkg.tar.zst
```

**AppImage (pretty much any distro)**
```bash
# install python3, python3-venv and ffmpeg first
chmod +x Spowlo-*.AppImage
./Spowlo-*.AppImage
```

</details>

<details>
<summary><b>Windows (x86_64)</b></summary>

Grab `Spowlo-*-windows-x64-setup.exe`.

The setup needs Java 17 or newer to start. If it can't find one, it offers to install Eclipse Temurin 21 with winget.

The setup wizard can install Python 3.10+ and FFmpeg for you. To install everything first (PowerShell):

```powershell
winget install -e --id EclipseAdoptium.Temurin.21.JRE
winget install -e --id Python.Python.3.12
winget install -e --id Gyan.FFmpeg.Essentials
```

Run the `.exe`, pick the install and download folders, and choose which shortcuts you want. It installs per user in `%LOCALAPPDATA%\Programs\Spowlo` and adds an uninstaller (which you won't use, probably).

</details>

## 🌍 Translation

We are currently setting up a new platform to manage translations. Stay tuned for updates! If you want to help, feel free to open an Issue or Pull Request.

## 📖 Credits & Acknowledgment

"A massive thank you to **BobbyESP**, the original creator of Spowlo. His work on the architecture, UI, and the complex Python-Android integration laid the foundation for everything we have here. This fork exists to honor that effort and keep the project serving the community."  
-Eutalix

"Spowlo is an incredible project that I find myself coming back to every now and then. This fork is a culmination of months of thought and attempts. <3

I'd also like to thank Eutalix, whose fork kept Spowlo alive after BobbyESP stepped down. We maintain the project together now, and it's quite the honor"  
-SomeRedstone

### Original Credits by BobbyESP:
- Thanks to [xnetcat](https://github.com/xnetcat) for it's help with some spotDL related things!
- Thanks to [Seal](https://github.com/JunkFood02/Seal) and [JunkFood02](https://github.com/JunkFood02) for some of the code of the app and UI ideas. (Without you, this app would not have existed). I learnt a lot about architectures, coroutines, Jetpack Compose...
- [Philipp Lackner](https://www.youtube.com/c/PhilippLackner). Infinite thanks to you, Philipp. You made me learn infinite things with just a few videos.
- [Material color utilities](https://github.com/material-foundation/material-color-utilities) for having Material You coloring support in any device.
- Katoka, for the app name. (Thank you! Without your moral support I couldn't have done the app hahaha)
- [MoureDev by Brais Moure](https://www.youtube.com/c/MouredevApps)
- [Programación Android by AristiDevs](https://www.youtube.com/c/AristiDevs)

And also thank you all for the internal tests of the app!

