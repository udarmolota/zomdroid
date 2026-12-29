# Changelog

Every version of Zomdroid, newest first. The version number in a section links to its release page with screenshots and files.

- [1.6.0](#160---2026-12-27) — Steam servers, game graphics presets, less video memory in Build 42
- [1.5.5](#155---2026-12-11) — Steam downloads fixed, Steam play time, gyroscope aim, Build 42.23 pre-release
- [1.5.4](#154---2026-11-28) — Instance from a Steam download, Viewpoint on 42.22, hosting with mods fixed
- [1.5.3](#153---2026-11-11) — Build 42.22 support, Steam Workshop in the launcher, Safe start option
- [1.5.2](#152---2026-10-19) — Mods screen, MobileGlues renderer, icon packs
- [1.5.1](#151---2026-10-06) — Project Viewpoint (0.1.5a-hotfix) support, GL4ES KI5 fix
- [1.5.0](#150---2026-09-17) — Server hosting, native macOS libraries, GOG
- [1.4.9](#149---2026-09-04) — ETC2 compression, per-instance Settings, Quick Save on B41
- [1.4.8](#148---2026-08-18) — Animations mods are supported, Quick Save new feature, suggested presets
- [1.4.7](#147---2026-07-30) — 42.20 support, NG_GL4ES for all b42, VOIP fixed
- [1.4.6](#146---2026-07-07) — New renderer NG_GL4ES for b42!
- [1.4.5](#145---2026-06-07) — Steam Game & Mod Downloader, New Control Elements & Custom Icons
- [1.4.4](#144---2026-05-26) — Controls Redesign, Mod Downloads & Mouse Sensitivity
- [1.4.3](#143---2026-05-07) — Build 42.17 support + Mod Fix & ZombieBuddy
- [1.4.2](#142---2026-04-17) — Fresh look, JVM presets helper, BetterFPS install helper + Mod Fix optioner & mod fixes
- [1.4.1](#141---2026-04-04) — Voice Chat, Version Checker, Controls & Localization
- [1.4.0](#140---2026-03-20) — Custom Driver, Log Export, Localization
- [1.3.8](#138---2026-03-11) — Build 42.15 support, default resolution 65%
- [1.3.7](#137---2026-03-04) — Virtual Keyboard Layout (VKBD) + Fix for Physical Keyboards
- [1.3.6](#136---2026-02-21) — Stability Update, Mini‑Keyboard, Debug Mode, 42 MP, 42.14 can run
- [1.3.5](#135---2026-02-17) — Import/Export
- [1.3.4](#134---2026-02-15) — Loading Saves, Mods, Layouts
- [1.3.3](#133---2026-02-11) — Build 42.13 can run!
- [1.3.2](#132---2026-02-06) — Build 42.12 can run!
- [1.3.1](#131---2026-02-03) — Java 25, Freedreno 8XX, V-button
- [1.3.0](#130---2026-01-22) — JVM Args & Tap‑to‑Open Menus
- [1.2.9.v5](#129v5---2026-01-08) — First release in 2026
- [1.2.9.v4](#129v4---2025-12-24) — Christmas mini update
- [1.2.9.v2](#129v2---2025-12-14) — Xbox Controller Support
- [1.2.9](#129---2025-12-05) — Java 21 update
- [1.2.8](#128---2025-11-15) — On-Screen Layout to File + Minor Fixes
- [1.2.6](#126---2025-11-02) — Physical keyboard support + another feature
- [1.2.4.v5](#124v5---2025-10-21) — Minor fixes
- [1.2.4.v2](#124v2---2025-10-17) — Multiplayer
- [1.2.4](#124---2025-10-13) — Native libraries from Build 42.12, gamepad improvements
- [1.2.3.v2](#123v2---2025-09-29) — Extended gamepad trigger support
- [1.2.3](#123---2025-09-15) — Gamepad mapper patch (removed GUIDE)
- [1.2.0](#120---2025-09-14) — Initial release with basic gamepad support

---

## Unreleased

### New

✅ **Start Build 42 from a native image.** ⚠️ **Experimental.** A native image is the game's own Java code, compiled for your phone on your PC from your own copy of the game. Import its ZIP under **Optimization → Native image**, and the instance starts without the Java runtime; your saves, settings and Lua mods stay in use. One switch goes back to Java. There are rules:

- only import an image you made yourself: it is program code and runs with all the rights of the launcher;
- it fits one version of the game, so after a game update you need a new one;
- Java mods (ZombieBuddy), hosting and joining Steam servers need Java.

---

## [1.6.0](https://github.com/udarmolota/zomdroid/releases/tag/v1.6.0) - 2026-12-27

**Steam servers, game graphics presets, less video memory in Build 42**

### New

✅ **Join Steam servers in Build 42.** Switch on **Join Steam servers** in the **Steam Account** screen, start the game and connect by IP address. ⚠️ **Experimental**, and there are rules:

- you need a Steam account that owns Project Zomboid;
- your game version must be the same as the server's;
- the mods the server requires must be installed beforehand;
- **servers with VAC are not supported**, to keep your Steam account safe.

✅ **Game graphics: Low, Normal, High.** One tap in the instance settings sets the game's own graphics options, and you can see the list of what is set. A light shows whether your current settings suit your phone. Build 42 only.

✅ **Less video memory in Build 42.** The launcher now frees map pictures and character textures the game no longer needs, and saves memory on lighting. This matters most on phones with 8 GB of RAM.

✅ **On-screen keyboard on tap.** Tap a text field in the game, and the keyboard opens by itself.

✅ **New driver for ZINK: Freedreno v26.3** (Adreno only). The driver list now shows versions. Two drivers nobody used, TURNIP 7xx new and TURNIP 6xx, are removed: if you had one of them selected, the launcher switches to the driver suggested for your phone.

✅ **Custom driver from a ZIP.** It is loaded right from the driver list, as an .so file or a ZIP.

✅ **Build 42 requirements.** The launcher warns you before the install if your phone is too weak for Build 42. See the [full requirements table](https://github.com/udarmolota/zomdroid#system-requirements).

### Fixed

✅ **Build 42.23:** the main menu has its background again.

✅ **Gamepad mapping:** one press of LT is no longer saved as both triggers, and Reset works.

✅ **The A button in Build 42.22** on a gamepad: the fix is now part of the launcher itself. The old one added a file to the game, and some servers refused to let you in because of it. The launcher removes that file for you. If you installed the separate ZomdroidControllerFix mod, you can delete it.

✅ **Mod updates.** They install by themselves after the download, whatever screen you are on. Updates are found more reliably, and the launcher tells you how many mods could not be checked. For some mods installed with an earlier launcher version, the check becomes accurate only after you reinstall them once in 1.6.0.

✅ **PZ Optimization:** the installation no longer hangs on Android 11-13, and its current builds with more than 2048 files can be installed. We still ask you to think many times before installing this mod.

### Changed

✅ **Default gamepad layout:** icons instead of the V and KB labels.

✅ **Bug reports** show the phone's processor and the version of a custom driver.

---

## [1.5.5](https://github.com/udarmolota/zomdroid/releases/tag/v1.5.5) - 2026-12-11

**Steam downloads fixed, Steam play time, gyroscope aim, Build 42.23 pre-release**

### Important

⚠️ **Downloads from Steam work again.** Around December 10 Steam changed the way apps connect to it, and no launcher version up to 1.5.4 can download the game, mods or libraries any more. Update to 1.5.5 to download again.

### New

✅ **Build 42.23 (pre-release) starts.** Known issue: the main menu has a **black background**, because its video background cannot play on Android. Everything else in the menu works. This will be fixed when 42.23 leaves pre-release. To download it, open **Download from Steam → Game** and paste this into the manifest field:

`-manifest 5551071896239991157 -beta pre-release`

✅ **Remember Steam sign-in.** Tick "Remember Steam sign-in" when you download the game, and the next downloads no longer ask for your password and Steam Guard. Only an encrypted sign-in token is kept on your phone; the password is never saved. The new **Steam Account** screen in the side menu shows the remembered account and lets you forget it.

✅ **Count play time on Steam.** Switch it on in **Steam Account**, and the hours you play in Zomdroid are [counted on your Steam account](https://steamcommunity.com/my/games/?tab=recent). The game start then signs in to Steam first, and the sign-in window always offers **Play without Steam**. Your friends do not see you online.

✅ **Check mods for updates.** On the Mods screen, mods from the Steam Workshop get an update icon: green when a newer version is out. "Check all" checks every mod at once, and an update is downloaded and installed in one step. A mod installed from a file can be linked to its Workshop page by hand.

✅ **Gyroscope aim** in gamepad mode. While the right stick is held, turning the phone turns your aim. Sensitivity up to 10 and a switch for the other direction, in the instance settings. ⚠️ **Fully experimental:** this release came out earlier than planned, so the feature has had little testing.

✅ **Console style for on-screen buttons**, now the default for the gamepad layout: pale buttons with a coloured outline, rounded LB / LT / RB / RT, and A / B / X / Y in gamepad colours.

✅ **Flash on button press.** A new switch next to "Vibrate on button press": the outline of a pressed button lights up for a moment. On the D-pad only the pressed direction flashes.

✅ **Home-screen shortcuts.** "Add to home screen" in an instance's menu puts a shortcut on your home screen that starts this instance right away. Your instances are also in the app icon's long-press menu.

✅ **Wiki:** on a dual-screen device, try [ZomboidDS](https://github.com/Space001000/ZomboidDS) by @Space001000.

### Fixed

✅ **Long downloads no longer stop with "Aborted".** When the connection to Steam drops in the middle of a game or mod download, the launcher signs in again and carries on.

✅ **The game closed silently at start** on some phones. Fixed.

✅ **Mod import:** the progress window appears at once instead of after a pause.

### Changed

✅ **"Enable on-screen touch controls"** moved to the end of the Controls settings and now explains itself: it forces the on-screen buttons on for phones on which the game wrongly sees a gamepad and hides them. While it is on, a real gamepad is ignored.

✅ **Delete** in an instance's menu is red.

✅ **Bug reports** list the connected gamepads, keyboards and mice, so "my gamepad is not recognised" can be answered from the report.

---

## [1.5.4](https://github.com/udarmolota/zomdroid/releases/tag/1.5.4) - 2026-11-28

**Instance from a Steam download, Viewpoint on 42.22, hosting with mods fixed**

### New

✅ **Create an instance straight from a Steam download.** When the game finishes downloading, make an instance from it in one step, and the New instance screen offers your finished Steam downloads. Thanks to **@Space001000** for this pull request!

✅ **"Latest version tested with Zomdroid"** for Build 42 Steam downloads, on by default: you get the newest game build we know works, not a fresh TIS build that may not start yet. Untick it to get Steam's newest build.

✅ **Project Viewpoint** (first person) starts on Build 42.22.2 without any changes to the mod. Tested with Viewpoint 0.1.7 and ZombieBuddy 2.3.4; newer versions of either may behave differently. Snapdragon flagships only, ZINK_OSMESA with the **FREEDRENO_840** driver, about 20-30 FPS. It does not work on Mali.

✅ **Mods screen:** under each mod, its version and the game versions it is made for: **green** when your game fits, red when it doesn't. Switching a mod off in the world you continue now switches it off at game start too. Switching off a Java mod (ZombieBuddy mods) explains how to unload it completely (restart the launcher).

✅ **Instance card** shows the game version under the name, e.g. 42.22.2.

✅ **Fixed landscape** with a switch to turn the picture 180 degrees, instead of following the sensor.

✅ **Touchpad and mouse stick** draw a hand cursor. Thanks to **Willing-Run-8987** for the cursor image!

✅ **Toggle buttons:** a switched-on button gets an orange outline, so its icon and label stay readable.  Thanks to **Willing-Run-8987**  again.

✅ **Performance block in bug reports:** FPS, stalls, busiest threads, memory, temperature. It helps me find why your game is slow without asking you for more tests.

✅ On Android 13+ the launcher asks the system to keep the game's busiest threads on fast cores (ADPF).

### Fixed

✅ **Multiplayer hosting with mods:** mods whose files have capital letters in their names lost all their items, and mods picked in the server settings were not saved. Both fixed.

✅ **Build 42.22 on a gamepad:** the A button works again for harvesting, digging, building and every pick-a-tile action. The game's bug fixed in the launcher.

✅ **Mouse right click** no longer leaves the game on phones that send it as Back.

✅ **Workshop tab:** the launcher no longer closes when you leave it in the background after browsing.

✅ **Custom Vulkan driver:** one more way to load it on phones where it failed before.

✅ **Build 41 dedicated server** no longer stops on missing animations.

✅ **GOG:** Project Zomboid is found in big libraries (350+ games).

✅ **Bottom bar** no longer leaves a gap with 3-button navigation.

✅ The crash warning at launch is gone.

### Known issue

Some players see thin white edges around characters and zombies on ZINK and MobileGlues. It is cosmetic and I am looking into it for the next version.

### About mods

I no longer adapt the launcher to every mod that breaks. If the game crashes or misbehaves with mods, run **Safe start** first: it tells you whether the mods are the cause.

---

## [1.5.3](https://github.com/udarmolota/zomdroid/releases/tag/v1.5.3) - 2026-11-11

**Build 42.22 support, Steam Workshop in the launcher, Safe start option**

> 🔐 **From 1.5.3 Zomdroid is signed with my own key.** It still installs over any earlier release as an update and keeps your instances. Download Zomdroid only from this Releases page: copies from APK sites are repacked, and nobody can tell what was changed in them. The certificate fingerprint is in the [README](https://github.com/udarmolota/zomdroid#download-only-from-github).

### New

✅ **Build 42.22** starts again. 42.22 ships a signed game file, and the launcher now works with it.

✅ **Steam Workshop inside the launcher.** Browse the Project Zomboid Workshop, tap **↓** on any mod or collection to queue it, and download them all with **Download (N)**. **A− / A+** set the text size. Third in the Download from Steam section, and in the new bottom bar.

✅ **Bottom bar:** Home, Game, Workshop, Import, Projects - the main screens one tap away, without the side menu.

✅ **Import / export on one screen.** Pick the instance once, then import or export saves, mods, game settings (options, sandbox presets, character builds), the controls layout and the custom driver. Five menu items became one.

✅ **Copy mods to another instance** of the same build (41 to 41, 42 to 42): on the Mods screen, pick the target and tick the mods, with **Check all / Uncheck all**. Mods the target already has are left as they are. ZombieBuddy is not copied: install it on the Optimization screen for that instance.

✅ **Safe start** (⋮ on the instance card): one run with the recommended settings, no mods and default game options, on its own empty profile. If it reaches the main menu, your problem comes from mods or settings of that instance. Your mods, settings and saves are not touched.

✅ **Turnip v26.2 for Adreno 7xx** (TURNIP_7XX_NEW, from RimDroid). Driver autodetect picks it for Adreno 630-690 on Android 15+.

✅ **Projects:** the other launchers and games I make, with their latest versions.

✅ **Links in the game menu** open in your Android browser.

✅ **Bug reports** name the likely cause when the log shows a known one, say how the last runs ended, and the email text is in English.

### Fixed

✅ **Custom Vulkan driver** is kept when the launcher updates its libraries: no more loading it again after every update. If it is missing anyway, the start says so instead of a black screen.

✅ **Renderers by build:** Build 41 no longer offers NG_GL4ES and MobileGlues, Build 42 no longer offers GL4ES. A wrong choice left from before is switched at launch.

✅ **Downloads are faster:** several parts of a file at once, and a failed mod is tried once more at the end.

✅ **Big mod archives (1-5 GB)** import without running out of memory, and every import error now shows a message.

✅ **Gamepad mapper:** any button can take the LT/RT slot.

✅ **Build 42:** a Build 41 BetterFPS left in the game files is taken out at launch.

### About mods

I no longer adapt the launcher to every mod that breaks. If the game crashes or misbehaves with mods, run **Safe start** first: it tells you whether the mods are the cause. Project Viewpoint works up to Build 42.21 and was not tested after that.

---

## [1.5.2](https://github.com/udarmolota/zomdroid/releases/tag/v1.5.2) - 2026-10-19

**Mods screen, MobileGlues renderer, icon packs**

> ⚠️ Using a custom Vulkan driver? After updating, load it again in the instance settings. The update replaces the launcher's libraries, and the custom driver file is removed with them. Without it the game starts to a black screen.

### New

✅ **Mods screen.** Switch mods on and off and set their load order from the launcher, for new games or for each existing save (single-player). **Sort** orders the active mods by the rules their authors give; **Enable all / Disable all** handle lists of a hundred mods and more. Mods made for another game build are marked red and can't be switched on, and saves whose first start failed are marked too. A mod that crashes the game before the main menu can now be switched off without starting the game.

✅ **Export mods.** On the Mods screen, pick mods and pack them into one ZIP in Downloads/zomdroid. Import mods takes it back, here or on another device.

✅ **MobileGlues renderer** for everyone (b42). Often the fastest one. Based on the "astra" fork of MobileGlues by mepetz (Willing-Upstairs-580). Works on both: Mali and Snapdragon. Not tested on others yet.

✅ **PZ Optimization** in one tap from the Optimization screen: install, and Restore to remove it again.

✅ **Button icons.** Icon packs for your layout: 3D, Gamepad, Shooter and Spiffo (colour and black & white), or import your own ZIP. In the controls editor any button can take a picture from a pack (**Pack**) or your own (**Custom**), with a size slider. Round and rectangular buttons get the right version automatically, and driving layouts get pedals and steering on W/S/A/D. Thanks to loseray99, Smooth-Designer7162 and Willing-Run-8987 for the pictures.

✅ **Touchpad:** up to 320% size, or **Full screen**: invisible in the game and catching touches anywhere other buttons are not. Options for no frame and no label.

✅ **Controls editor:** a fine grid, and a dragged button snaps to it when you lift the finger. The keyboard layout (vkbd) has a new, cleaner default.

✅ **Steam downloader:** Workshop collections and links.

✅ **Project Zomboid news** from Steam on the home screen.

✅ **Report a bug** is a screen now: pick the game, then send by email (only mail apps are listed), or save the report to a file and send it from another device - for handhelds and consoles without a mail app. Export Game Log is part of it.

✅ Instance settings show which instance you are editing.

### Fixed

✅ **Build 42.21:** the game's own Android libraries for lighting, pathfinding and zombie population run natively, so the macOS libraries are no longer needed there. On start the launcher checks every game library against the game and falls back automatically if one doesn't match.

✅ **Custom Vulkan driver:** when the driver needs a system library the launcher can't reach, it now borrows it or falls back cleanly instead of a black screen.

✅ **ZINK keeps its shader cache**, so later launches load faster.

✅ **PZ Optimization for Build 42.20.4, adapted for Zomdroid** by mepetz aka Willing-Upstairs-580: [download](https://www.mediafire.com/file/4hcpfdo7ok7rhyh/PZOpt-T04B-SF1-FD2-Clean-LocalLightFix-r1.zip/file). Install it on the Optimization screen (PZ Optimization → Install / Update). For 42.20.4 only (Steam manifest 6267392422221692966); on 42.21 use the regular PZ Optimization builds.

---

## [1.5.1](https://github.com/udarmolota/zomdroid/releases/tag/v1.5.1) - 2026-10-06

**Project Viewpoint (0.1.5a-hotfix) support, GL4ES KI5 fix**

> ⚠️ Using a custom Vulkan driver? After updating, load it again in the instance settings. The update replaces the launcher's libraries, and the custom driver file is removed with them. Without it the game starts to a black screen.

### Fixed

✅ **Puddles on low settings** are no longer red. In v1.5.0v3 we changed our ZINK build so the PZ3D mod could run. That change made the game switch to a rendering path ZINK can't handle, and puddles on low settings turned into red textures. PZ3D no longer runs anyway, so we simply rolled the change back.

✅ **ZBBetterFPS no longer crashes** the game when installed through the regular mod import. Our fixed copy of the mod used to arrive only through the Optimization menu, so on some phones a mod installed the usual way still crashed. Now the launcher checks the mod at every start and puts in the fixed copy, however it was installed.

✅ **GL4ES: the interface no longer disappears near KI5**/Autotsar vehicles (for a few players it turned green instead).

✅ **GL4ES: a memory leak on Build 41.78 is fixed**.

✅ **Build 42.21: honest note.** The new game version calls a function our launcher didn't support yet, on every frame, and each call produced an error. That made the game heavier to run. The function is now handled quietly.

✅ **Project Viewpoint (Build 42.21) support**. Experimental. This information is correct as of October 6, 2026, for Viewpoint 0.1.5a-hotfix. What you need:

- ZombieBuddy plus the ZombieBuddy fix mod: "[B42] Temporary 42.21 Fix for ZombieBuddy": install _ZombieBuddy_ in _Optimization_, then install the fix ZIP in the same place.
- Renderer ZINK_OSMESA (only), Vulkan driver Freedreno 830/840 or custom Turnip drivers v25-v26.
- Viewpoint mod

Viewpoint's default settings can freeze the screen on a phone because of the load, so when the mod is installed, Zomdroid replaces them with its lightest preset, Potato, right away. And don't forget to restart the launcher after enabling ZombieBuddy.

---

## [1.5.0](https://github.com/udarmolota/zomdroid/releases/tag/1.5.0) - 2026-09-17

**Server hosting, native macOS libraries, GOG**

### 🙏 Special thanks
**Willing-Upstairs-580** — for the idea (and the persistence) behind the native macOS libraries.  
**Wakort aka Borshch_5000** — for the help with making the server work.  
**sr_owen1** — for the idea of improving the settings.  
And to all the testers who didn't spare their time testing the launcher! 💛

### Main features
✅ **Server hosting on the phone** — turn on **Allow server hosting** in the instance settings, launch the game and choose **Host**. Friends on the same Wi-Fi can join right away. For players outside your network the game opens its port through the router's **UPnP**, and a status window shows whether the port was mapped and which addresses to share. Build 41 needs two multiplayer libraries, which you can download from Steam or load from a file in **Additional libraries**. While hosting is on, the game runs on its own profile with its own saves, mods and settings: turn the switch off again for normal play. The instance card shows a reminder while it is on. **Experimental**.

<details>
<summary>Server memory and limits</summary>

- **Build 42:** the server needs at least **2 GB** for two players.
- **Build 41:** **1 GB** is enough for two players.
- Both assume a stable, fast home Wi-Fi.
- On a mobile network there is no router to ask, so UPnP cannot open the port — a virtual-network app such as ZeroTier, installed on both devices, is one way to connect anyway.
- The longest possible session and the maximum number of players are not known yet — we will be glad to get your reports and feedback.

</details>

✅ **Dedicated server** — instance menu (⋮) → **Start Server** runs only the Project Zomboid server on the phone, without a local player, and others join from their devices. Handy if you have two Android devices at home: one runs just the server, so it can get more memory and take more players. Continue a world by its profile name or create a new one; set Java memory, port, maximum players, save interval, passwords, mods and maps, or edit the PZ configuration files directly. The panel can be closed and the screen turned off while it runs, and **Save and stop** shuts it down cleanly. Experimental.

✅ **Native macOS libraries (Build 42.20+)** — three of the game's libraries (`libLighting.dylib`, `libPZPathFind.dylib`, `libPZPopMan.dylib`: lighting, pathfinding and zombie population) can run as native ARM64 code taken from the macOS version of the game instead of going through box64 emulation. Less CPU load and fewer freezes; testers on mid-range phones report higher FPS. Download them from Steam (you need to own the game; the full macOS game is not downloaded) or load a ZIP in **Additional libraries**. Installed libraries are used right away; single ones can be turned off under **Libraries in use**. Experimental.

✅ **Download from GOG** — sign in with your GOG account in the side menu, pick the game and download its Linux installer. **Create an instance** installs straight from it. The new-instance screen also accepts a ZIP with the GOG `.sh` installer inside.

✅ **Import/Export of game files** — the **Import/Export Game Settings** screen now has three tabs: game settings (`options.ini`), **sandbox presets** and **character builds and outfits**. Everything travels as a .zip. Builds and outfits are merged by name with the ones already on the phone; a preset with the same name is replaced.

✅ **Readable controls editor** — control types are shown with clear, translated names instead of internal IDs like `STICK_WASD` or `BUTTON_RECT`.

✅ **First steps on the home screen** — with no instance yet, the home screen explains what an instance is and offers **Quick start**, **Download from Steam** and **Download from GOG**.

### Changed
✅ **The game's own mouse cursor follows the game option live.** The Android pointer and the on-screen mouse arrow now hide or come back as soon as the game saves **Lock cursor to window** — no restart needed, and it also works on the hosting profile.

✅ **Sound and physics without emulation.** The game's own Android ARM64 FMOD library is used instead of the emulated x86_64 one (switch in **Additional libraries**), and on Build 42.20+ the game's own ARM64 Bullet physics library runs natively.

✅ **Updated wiki** — a new GOG section and updated first steps.

### 📢 Patch v1.5.0v2
✅ **One of Build 42's problems is gone: the constant 100% CPU load.** The game keeps one core fully busy at all times, even sitting in the main menu doing nothing — it spins instead of waiting. On a phone that means heat, throttling and battery drain for no work at all. The launcher now lets those threads sleep when there is nothing to draw or calculate. Frame rate is unaffected.

✅ **Mods for the server now come from the same folder as the game.** Hosting used to run on its own mods folder, so mods installed in the launcher were invisible to the server and had to be copied by hand. Now there is one folder for both: install a mod once, and normal play, hosting and the dedicated server all see it. Mods you copied by hand earlier are kept and merged in.

✅ **A clearer message when hosting can't get a public address.** If your provider keeps you behind its own router (this is called CGNAT), UPnP opens the port on your router but friends on the internet still can't connect, and nothing on your side can change that. Instead of showing an address that cannot work, the hosting window now says what is going on. The wiki explains the way around it — a shared virtual network such as ZeroTier.

✅ **New: an info panel in the game.** Turn it on in the instance settings, under "In-game display": Off, Only FPS, or the full panel — GPU and CPU load, memory, power draw, temperature and an FPS graph in one line at the top. Handy for seeing what actually slows things down, and for screenshots when you report a problem.

### 📢 Patch v1.5.0v3

✅ **Mods built on ZombieBuddy work again**. The launcher's own agent carried an old copy of a library that ZombieBuddy mods rely on, and it quietly took priority over theirs. Mods compiled for the newer Java loaded fine but did nothing. The launcher now keeps its copy to itself, so ZombieBuddy mods get the version they ship with.

✅ **PZ3D mod runs on ZINK**. The first/third-person camera mod works on ZINK_ZFA and ZINK_OSMESA, which in practice means Snapdragon phones. Our ZINK build was missing three OpenGL functions the mod needs for its shadows, and that crashed the game the moment you pressed Insert. On NG_GL4ES the mod still can't draw its 3D view. Keep in mind the mod is in early development and its author asks for at least 4 GB of memory for the game, which is a lot for a phone.

✅ **Faster Workshop downloads**. Mods now download several files at once instead of one by one. You'll feel it most on maps and texture packs made of many small files.

✅ **Fewer failed Steam connections**. Steam often drops the first connection attempts. The launcher now retries up to 10 times, waiting a little longer each time, instead of giving up after 5.

### 📢 Patch v1.5.0v4
✅ **Build 42.21 now starts.** The new version loads its window icons through a graphics library we didn't ship yet, so the game closed right after launch, before the main menu. The launcher now includes it. Older builds aren't affected.

⚠️ **Using the native macOS libraries?** After updating your game to 42.21, download them again (Additional libraries → Download from Steam, or load a new ZIP). The pathfinding library changed in 42.21, and the old one crashes the game when you enter the world.

✅ **Mod download on the Import mods** page. It didn't work well, and its "from Steam" label was misleading: the download actually goes through a third-party website. That site packs its archives in an unusual way, which our import handled badly and often reported as an error. The label now says what it really is, and those archives should install much better.

### Known issues
⚠️ Build 41 with KI5/Autotsar vehicles on GL4ES: the interface may turn green or disappear completely near those vehicles. Turning off reflections in the game settings avoids it.

⚠️ Phones with little free memory can still stutter while driving through towns.

---

## [1.4.9](https://github.com/udarmolota/zomdroid/releases/tag/v1.4.9) - 2026-09-04

**ETC2 compression, per-instance Settings, Quick Save on B41**

### Main features
✅ **ETC2 texture compression** — on by default for NG_GL4ES and both ZINK renderers. Large textures are kept at **full resolution** in a quarter of the video memory, which is what keeps the game alive on 6–8 GB devices. Comes with a shared on-disk cache (ZINK and  
NG_GL4ES use the same one) and a **Clear** button in Settings. Can be switched off per instance.

✅ **Pinch to zoom** — two fingers on the game surface zoom the camera.

✅ **Quick Save (F10) on Build 41** — the world backup and restore were Build 42 only and now work on both builds.

✅ **Per-instance settings** — renderer, JVM arguments, environment variables, resolution scale and the memory saver are now stored per game instance. Only the theme stays global. Instance settings moved to the gear icon on the instance card.

✅ **The game's own mouse cursor** — with a mouse attached, the Android pointer is hidden when the game's "Lock cursor to window" option is on, so only the game's cursor is drawn.

### Changed
✅ **NG_GL4ES no longer ships with texture shrinking.** The recommended preset now sets `LIBGL_SHRINK=0`. ETC2 replaces it at the same memory cost but at four times the detail, so the faint grid of seams on the ground is gone.

### Technical
🛠️ Black wet ground and puddles on NG_GL4ES low settings.

🛠️ ZBBetterFPS: removed the one patch that crashed Build 42.20 when its `optimizeIsoMovingObject` option was enabled. The other twelve optimizations are untouched.

🛠️ Bug reports are now built even when no instance is installed.

---

## [1.4.8](https://github.com/udarmolota/zomdroid/releases/tag/v1.4.8) - 2026-08-18

**Animations mods are supported, Quick Save new feature, suggested presets**

_💛 Thanks to Willing-Run-8987, Greyrat01 and special thanks to Willing-Upstairs-580 - for the exceptionally thorough Assimp skinning analysis that led us to the real cause!_

### Main features
✅ **Quick Save (F10) b42** — a real backup of your world you can return to after a crash or a death. Turn it on in `Settings → Features` and read the note there. The F10 button ships with the new control layouts; on a layout from an older version, add it yourself in the controls editor: input type `MNK`, binding `KEY_F10`.

✅ **Fixed a bug with joining some multiplayer servers** — the join screen no longer freezes with unclickable buttons.

✅ **Animated mods are now supported** — mod vehicles and hairstyles sit where they should: each game build now uses its own model importer.

✅ **Suggested presets** — one tap in Settings applies the renderer, texture shrinking and Java arguments that fit your device and game build. ZINK now detects your GPU and starts with the matching Vulkan driver.

✅ **NG_GL4ES updated to v40** — black areas, car glitches and map fps drops are smaller, faster per-frame paths on Mali.

✅ **The Steam downloader** downloads the game much faster.

✅ **In-app release notes** feature.

### Also in the app:
✅ We do have the **batch mods import**! Just compress your mods into one file.

✅ **LIBGL_SHRINK made easy** — a selector with a reference table for NG_GL4ES texture shrinking, right in Settings.

✅ **Touchpad — tap-to-click can now be turned off**, so an accidental tap while moving the cursor doesn't click things (server admins asked for this).

✅ **Better menu footer** — the link icons are labelled, the donate icon is easier to recognize, and there's now a link to RimDroid, our launcher for RimWorld.

### Technical:
✅ **LT/RT input changes and gamepad mapper polish** — triggers no longer stick or close wizard steps on their own.

✅ **Better logs in bug reports** — device, renderer, driver and settings in the header.

### Patch v1.4.8v2
✅ **Includes a fix for the bug that prevented installing build 42 instances** on smartphones running Android 11 - the launcher would unexpectedly close.  
### Patch v1.4.8v3
**Mods**

✅ **Fixed the bug that broke mods on 1.4.8.** Our own mod file-name workaround was multiplying every mod's files many times over, which corrupted animation transitions — animation mods, clothing mods and mod scenes stopped working. Many of the "this mod is broken" reports since 1.4.8 came from this. No reinstall needed: the cleanup runs by itself at the next launch.

**Vehicles**

✅ **Build 41 + GL4ES: fixed vehicle colours** going black on KI5 and Autotsar mods — a value their shaders set was being dropped.

✅ **Build 42 + NG_GL4ES: fixed missing or broken visuals** on several Mali devices

---

## [1.4.7](https://github.com/udarmolota/zomdroid/releases/tag/v1.4.7) - 2026-07-30

**42.20 support, NG_GL4ES for all b42, VOIP fixed**

🛑**If you already tried Build 42.20 before this release, delete that instance and create it again after updating. That said, a clean install is always the safer choice — it avoids leftovers from old installs and possible conflicts.** 🛑

_Special thanks to Willing-Run-8987, sr_owen1, Willing-Upstairs-580, bottomlesstopper for their help!_

### Main features
✅ **Build 42.20 support** - the launcher now runs Build 42.20 out of the box.

✅ **NG_GL4ES works on every Build 42 version now** - no longer stuck at 42.12.

✅ **New "Recommended for Build 42" preset** - one button in Settings → Advanced → JVM arguments applies a tuned setup that helps with crashes and memory issues on latest Build 42.

✅ **Steam downloader fixed** -  it was pulling the wrong build after Valve reorganized their branches; downloading the latest Build 41 or Build 42 now works correctly again. You can also grab a specific older version instead — paste its manifest info into the manifest field, there's a link right in the downloader screen showing you where to find it.

### Also in the app:
✅ **Better bug reports** - reports now include more of the game's own logs, so issues get fixed faster. Report files are also timestamped now. Option to send a bug report to the project's developer.

✅ **D-pad now supports custom images**, like every other button.

✅ **Daily update check** - a small badge lets you know when a new version is out.

✅ **"Render Less Zombie" for Build 41** - new optimization helper, next to BetterFPS.

✅ **Fixed a VOIP crash** - full-duplex voice chat (talking and listening at the same time) no longer crashes the game.

✅ **New custom VKBD layout** - thanks to _Willing-Run-8987_.

### Update: 1.4.7v4 fixes:
✅ **Fixed lighting on Build 42** — torches and car lights work again

✅ **Fixed black vehicles** and several shader issues on NG_GL4ES

✅ **New Memory saver option** for devices short on RAM for NG_GL4ES

✅ **Fixed the LT/L1 trigger** as held on Build 42.20 (character pushing by itself)

✅ **Updated Build 42 JVM preset** — re-apply it in Settings if you used the old one

---

## [1.4.6](https://github.com/udarmolota/zomdroid/releases/tag/v1.4.6) - 2026-07-07

**New renderer NG_GL4ES for b42!**

🛑IMPORTANT: This release requires a clean installation — please uninstall the previous version of the app first.🛑

_Special thanks to Willing-Run-8987, sr_owen1, Aggressive-Rest-1549 and Dani_773 for their help!_

### Main features
**✅ NG_GL4ES renderer** - The NG_GL4ES renderer has finally been added, allowing users on non‑Snapdragon devices to play build 42 without enabling the ANGLE driver, which not everyone has access to. This is the very first version of the renderer, so it still has several limitations, and the best build to use with it is 42.12 (_manifest 249541819024555413_). It also works on any build below 42.12, but it will not work on versions above 42.12. On builds lower than 42.12, the game may crash when opening the minimap, so sticking to 42.12 is recommended.  
The renderer will also work on Snapdragon devices, and if you’re tired of trying different drivers for ZINK, you can switch to NG_GL4ES — as long as you’re okay with playing on build 42.12.  
The launcher now selects the GL context version automatically by GPU:  
  ES 2.1 for Mali (planned to be fixed in the next versions), ES 3.1 for Adreno.

**✅ Automatic preset detection** - Added automatic Project Zomboid build detection when creating a new instance:  41 / 42 / 42.12+ are detected directly from the ZIP.

**✅ Better ZIP game files detection** - nested wrapper folders are now handled automatically.

**✅ Better logs** - Reworked log export into a ZIP report containing launcher logs, game logs, previous session logs, native crash dumps, and shader diagnostics. Added native crash capture via `crash.txt` / `native.log`, preserved after restart.

**✅ Launcher theme** - Added launcher theme selection.

**✅ Better on-screen controls** - button and radial-menu icons now respect shape and scale correctly. Updated scrollbar styling and applied community feedback fixes.

### Also in the app:
 **✅  Included 1.4.5 fixes**

   - Steam downloader UI no longer freezes on early connection drops,
   - Steam Guard handling was fixed, and log spam was reduced.

---

## [1.4.5](https://github.com/udarmolota/zomdroid/releases/tag/v1.4.5) - 2026-06-07

**Steam Game & Mod Downloader, New Control Elements & Custom Icons**

**🛑IMPORTANT: If you're upgrading from a version older than v1.4.2 (colored), uninstall the app first, otherwise the app will crash.🛑**

_Special thanks to Willing-Run-8987 and one Zomdroid player who preferred to stay anonymous for their contribution for this release and button ideas!_

✅ **Built-in Steam downloader** - Download the Project Zomboid (Linux) game right inside the app — no PC required.

 - Login via your Steam account — **confirm in the Steam Mobile app on your phone**.
 - Choose Build 41 or Build 42
- Latest version, or a specific one by manifest ID, background keep-alive.
- Download Workshop mods anonymously, **no login**.  Cancel if you changed your mind.
- Everything saves to the public Downloads/zomdroid folder (game as a folder, mods as a zip).
- Resume on interrupted downloads.
- Size hints (**B41 ≈ 6–7 GB, B42 ≈ 10–11 GB**) and a slow-download warning.

✅ **Changes in on-screen controls** — new elements & customization & haptic feedback.

- ScrollBar element — drag to scroll your inventory.
- RadialMenu element — circular swipe button: 4 programmable directions + center label.
- Button fill styles: Outline / Filled / Glass.
- Custom image icons for buttons  — load your own PNGs (tinted by button color, or keep original colors).
- Toggle-button ON indicator — orange highlight (outline + inner content).
- Haptic feedback on press (optional setting, off by default).

**✅ Menu**

- Steam moved to its own group with a new icon.
- Bottom icon row (wiki / donate / reddit / version).

---

## [1.4.4](https://github.com/udarmolota/zomdroid/releases/tag/v1.4.4) - 2026-05-26

**Controls Redesign, Mod Downloads & Mouse Sensitivity**

🛑IMPORTANT: If you're upgrading from a version older than v1.4.2 (colored), uninstall the app first, otherwise the app will crash.🛑

✅ **Separate Controls:**  Each instance now has its own unique layout and background files.

✅ **Controls Editor Overhaul:** Fresh new design for the controls editing window.

**✅ Mouse Sensitivity:** Added a sensitivity slider for touch elements emulating mouse movement.

**✅ "To All" Opacity:** New "To All" button instantly applies the current opacity setting to every element in the layout.

**✅ Ultra-Low Opacity:** Reduced the minimum controls opacity limit from 10% down to 1%.

✅ **Direct Mod Downloads:** Added Steam mod downloading in the Import section via a third-party API (opens their website). _Note: Contains heavy ads on the first visit, but gets smoother later. Downloads are saved directly to your Downloads folder._

✅ **Game Settings Backup:** Added the ability to import and export game settings file.

✅ **Post-Creation MP Libs:** You can now inject native multiplayer libraries into a Build 41 instance after it has been created.

✅ **Adreno 6xx Legacy Driver:** Added a custom driver for older/low-end Adreno 600-series devices (fallback option if standard Freedreno fails).

✅ **Clearer Driver Names:** Renamed drivers for better clarity. Old names will still pop up in a message box when selected to prevent confusion.

✅ **BetterFPS Helper Fix:** Fixed issues with the BetterFPS helper.

✅ **Mod Import Fix:** Multi-mod archives are back! Fixed the archive extractor so you can once again unpack multiple mods from a single file at once.

---

## [1.4.3](https://github.com/udarmolota/zomdroid/releases/tag/v1.4.3) - 2026-05-07

**Build 42.17 support + Mod Fix & ZombieBuddy**

This release includes the half-way v1.4.2.v4 version.

_First of all, a very big thanks to @ClockSignificant7495 aka deadgamer182 for helping me with this release._

🛑 **IMPORTANT: If you're upgrading from a version older than v1.4.2 (colored), you need to uninstall the app first, otherwise the app will crash after the update.** 🛑

**✅ Build 42.17 support**

**✅ Improved Mod Fix algorithm**

**✅ JNI sig cache size restored to 64** - reduces cache misses on older devices, improving stability during long sessions on Build 41

**✅ Added mutex to JNI trampoline generation** - prevents race conditions during world load on Build 42

**✅ Keep the screen on when the game is open**

**✅ CPU/GPU detection** - when creating a new game instance, you will get a message with a better renderer suggestion

**✅ Optimization page updated:**

- **BetterFPS** now supports full mode, not just a single file — users can select a mode instead of uploading one file
- **Every Texture Optimized** helper added — replaces the texture pack for you (recommended for 4GB devices)
- **ZombieBuddy** framework installation added
- **ZB BetterFPS** mod installer added (works only with ZINK)

**✅ Gamepad connection handling reworked** — crashes on device connect/disconnect reduced (need more feedback)

**✅ Indonesian language added**

**✅ New menu icons**

**✅ Smart import** — mods can be wrapped in additional folders, the installer handles it now

**✅ Mod Fix merged with regular Import Mods** — no need to know if your mod needs fixing for the "double path issue", the installer handles it automatically

---

## [1.4.2](https://github.com/udarmolota/zomdroid/releases/tag/v1.4.2) - 2026-04-17

**Fresh look, JVM presets helper, BetterFPS install helper + Mod Fix optioner & mod fixes**

🛑 Please be aware that the new release requires a clean installation. Make sure to save any important files first, then delete the app and install it again. Otherwise, crashes may occur.

**✅ Fresh new design**  
The launcher has been refreshed with a new look and feel — a bit of Spiffo energy with warm accent colors and themed banners for each game build. We hope it feels more at home in the zombie apocalypse.

**✅ Optimization help for low-end devices (4–6 GB RAM)**  
A new Optimization screen has been added to the navigation menu with two ways to squeeze more performance out of your device:

 - _JVM argument presets_ — Balanced and Aggressive presets for 4 GB and 6 GB devices. Copy the preset that matches your RAM and paste it into the JVM arguments field in Settings. No guarantees, but a solid chance of improvement — we'd love to hear your results.
 - _BetterFPS mod installer_ — helps you install the _BetterFPS_ mod (Steam Workshop ID: 3022543997) for build 41, which reduces the tile render zone around the player for a 40–70% performance gain. You'll need to download the mod yourself and choose your preferred variant. More optimization mods may be added in future updates.

**✅ Mod compatibility fix — double path error**  
Some Build 42 mods (such as Tsar's Common Library) fail on Android due to a path case sensitivity issue, visible as a doubled path in the game log. The new Mod Fixes screen lets you load the mod as a ZIP and the launcher handles the rest automatically.  
Tested with: Tsar's Common Library (ID: 3402491515) + RotatorsLib + rSemiTruck, [B42] Simple Flashlight on Belt (ID: 3394588830), Spongie's Character Customisation (ID: 3414634809)..

**⚠️ Note on Voice Chat** (introduced in [v1.4.1](https://github.com/udarmolota/zomdroid/releases/tag/v1.4.1))  
Voice chat in multiplayer is still available but remains experimental. If you experience crashes when receiving incoming voice from other players, you can disable VOIP in the in-game Audio settings.

🙏 Special thanks to community members **deadgamer182** and **Liko** for ideas and contributions that helped shape this release.

---

## [1.4.1](https://github.com/udarmolota/zomdroid/releases/tag/v1.4.1) - 2026-04-04

**Voice Chat, Version Checker, Controls & Localization**

**✅ Voice Chat Support (Experimental)**  
Multiplayer voice chat is now enabled. Note: this feature is experimental — it may cause crashes on some devices when receiving incoming voice from other players. We need more data to investigate and fix these issues.  
If you experience problems, we'd greatly appreciate detailed feedback including your device model, chipset, and game build version.

⚠️ Important: if you are updating from a previous version, a clean reinstall is required for the microphone permission to be requested.  
Updating over an existing installation will not trigger the permission prompt.

**✅ Version Checker**  
Tap the new "Check for updates" item in the navigation menu to see your current version and check if a newer release is available on GitHub. A direct link to the release is provided if an update is found.

**✅ Environment Variables**  
Added an Environment Variables field in Settings — useful for advanced rendering tweaks and GPU driver flags (e.g. TU_DEBUG, ZINK_DEBUG, LIBGL_*).

⚠️Don’t touch it if you’re not sure what you’re doing.

**✅ Touchpad & Mouse Stick — Tap to Click**  
Single tap on the Touchpad and Mouse Stick on-screen controls now sends a left mouse click.

**✅ Preset Info**  
When creating a new game instance, selecting a build preset (Build 41 / 42 / 42.12+) now shows a short description — recommended RAM, supported devices, and what to expect.

**✅ Localization**  
More strings have been localized across the app into Russian, Portuguese (Brazil) and Chinese (Simplified).

**⚠️Important note:**  
The primary users of the ZINK (build 42) renderer are Snapdragon devices. Dimensity devices can also run ZINK using the system driver after enabling ANGLE for Zomdroid in the phone's Developer settings — this works mainly on newer Dimensity chipsets. Older Dimensity devices may have better luck with earlier Build 42 versions such as 42.6, which are less demanding.  
Non-Snapdragon devices may not run build 42.

---

## [1.4.0](https://github.com/udarmolota/zomdroid/releases/tag/v1.4.0) - 2026-03-20

**Custom Driver, Log Export, Localization**

**✅ Custom Vulkan Driver**  
You can now import your own Snapdragon Vulkan driver (**.so** file) via the new Import/Export Custom Driver menu item.  
The driver is loaded alongside the built-in ones — select **Custom Driver** in Settings after importing.  
Export your loaded driver to share or back it up — note that it will be lost on uninstall.

**✅ Game Log Export**  
Added Export Game Log menu item — exports **console.txt** directly from the game folder.  
Useful for bug reports and troubleshooting. If the game crashed before creating the Zomboid folder, the export will show a clear message.

**✅ Gamepad Fix (Split Screen)**  
Fixed gamepad inputs being blocked when a physical keyboard is connected (bug in v1.3.7).  
Split screen co-op with keyboard + gamepad now works correctly.

**✅ Localization**  
Added Russian by AI, Portuguese (Brazil) by AI and Chinese (Simplified)  by AI + @neighbor-bear translations.  
More strings have been extracted and localized across the app.

**✅ UI & Other**  
Added Reddit community link to the navigation menu.  
App version is now displayed at the bottom of the navigation menu.

---

## [1.3.8](https://github.com/udarmolota/zomdroid/releases/tag/v1.3.8) - 2026-03-11

**Build 42.15 support, default resolution 65%**

**✅ Build 42.15.x supported.**

**✅ Default screen resolution was changed from 100% to 65%.**

**✅ The in‑app Wiki has been updated.**

---

## [1.3.7](https://github.com/udarmolota/zomdroid/releases/tag/v1.3.7) - 2026-03-04

**Virtual Keyboard Layout (VKBD) + Fix for Physical Keyboards**

**✅ A bug from v1.3.6.v2 affecting players with physical keyboards has been fixed.**  
Gboard was intercepting hardware key presses and treating them as text input instead of game controls - this is now resolved.

**✅ Added an experimental on‑screen keyboard layout (VKBD) for playing with a virtual keyboard.**

⚠️ It does not work with gamepads yet.  
This layout was added because Build 42 currently does not support aimed shooting unless you play with a keyboard.

Full list of [keyboard shortcuts](https://pzwiki.net/wiki/Controls)

**Possible hotfixes will be added to this same release as additional files.**

**You can also revert back to the standard gamepad layout if needed. Or you can just import your old saved controls layout.**

**UPD:** Fixed an issue causing one of the three inputs (Right Click, STICK_MOUSE, STICK_WASD) to stop working when pressed at the same time.

**UPD-2:** Fixed a bug where non‑English language input was broken when using the native keyboard

**UPD-3:** In this patch we’ve added support for mouse wheel scrolling. There are two new bindings — **MOUSE_WHEEL_UP** and **MOUSE_WHEEL_DOWN** — and you can assign them to on‑screen buttons. And as a bonus, the physical mouse wheel can now scroll the inventory and zoom the map.

---

## [1.3.6](https://github.com/udarmolota/zomdroid/releases/tag/v1.3.6) - 2026-02-21

**Stability Update, Mini‑Keyboard, Debug Mode, 42 MP, 42.14 can run**

✅ **Stability & Performance**

 - The launcher is now more stable and optimized.
 - Less crashes.

✅ **Built‑in Mini Keyboard**

 - Added an integrated mini‑keyboard (English only, limited character set). It allows you to write notes on the map, adjust in‑game settings, and enter text in multiplayer connection fields.

⚠️ UPD: a new version with phone's keyboard added! ⚠️

✅ **A new KB button is used to toggle the keyboard**  
If you updated the launcher instead of installing it fresh, you’ll need to create this button manually:

- Create a new button named button_circle
- Set its type to MNK
- Bind it to `UI_TOGGLE_KEYBOARD`

✅ **Build 42.14 can run on Zomdroid**

✅ **Text Input Support**

 - Full text input is now supported.
 - You can type in multiplayer global chat using both:

1. A physical keyboard
2. The new built‑in mini‑keyboard (English only)

⚠️ Important: language switching on physical keyboards may not work inside the game. Set the desired language before launching the game.

✅ **Improved File Import/Export Logic**

 - Import handling files has been refined.

✅ **Debug Mode**

 - A Debug Mode switch has been added to the Settings menu. Some mods needs it to work properly.

**✅ Added a driver for Adreno 710 — Turnip GMEM**

✅ **Multiplayer Notes**

 - Multiplayer in builds 42.13 and 42.14 is working. You can set a connection with the new keyboard.  
However, it remains unstable (on PC too), and there are very few servers available. I managed to join only two servers, and both kicked me due to missing required mods. In theory, multiplayer should work — but most likely you’ll need to host your own server with specific settings.

⚠️ If you play multiplayer, don’t forget to create the T button. This button opens the multiplayer chat window and automatically focuses the text input field.

1. Create a new button `button_circle`
2. Set its type to `MNK`
3. Bind it to `KEY_T`

⚠️ Keep in mind: your client runs in `-nosteam` mode, and the server you join must also be started with `-nosteam`.

**Build 41.78 multiplayer works as before (still requires the two libraries from 42.12).**

---

## [1.3.5](https://github.com/udarmolota/zomdroid/releases/tag/v1.3.5) - 2026-02-17

**Import/Export**

🎨 **Launcher GUI Reworked - Saves & Mods Workflow Changed**

-  ✅ **Loading saves and mods during new game instance creation has been removed.**
-  ✅ **Saves and mods can now be imported into an already existing selected game instance.**
-  ✅ **Import is available via the main launcher menu with instance selection.**

⚠️ All imports (uploads) must be ZIP files with the correct internal folder structure.

⚠️ It’s important that your mods and saves match the version of the game you’re importing them into.

📤 **Export Functionality Added**

-  ✅ **Added export of Saves + Controls layout (controls.json)**
-  ✅ **Export destination is user-selectable.**
-  ✅ **Files are named in a clear and convenient way.**

⚠️ Available via the main launcher menu, with instance selection.

🔊 **New Unified FMOD Merge**

-  ✅ **Created a new merged FMOD implementation.**
-  ✅ **Supports all Project Zomboid versions from: 41.78 → 42.13.x**

🚀 **TURNIP Driver Added**

-  ✅ **TURNIP driver was announced in 1.3.4 but was not actually included.**
-  ✅ **It is now properly added 😄**

---

## [1.3.4](https://github.com/udarmolota/zomdroid/releases/tag/v1.3.4) - 2026-02-15

**Loading Saves, Mods, Layouts**

Today our launcher takes another step toward becoming the most user‑friendly GUI out there! Here’s what’s been added:

-  ✅ **Load a mods folder when creating a new instance**
-  ✅ **Load a saves folder when creating a new instance**

⚠️All uploads must be ZIP files with the correct internal folder structure.

**How to make a proper backup:**  
Go to:  
`Manage Storage → instances → Project Zomboid → Zomboid`

 Copy the **Saves** and **mods** folders somewhere outside (for example, into _Downloads_).  
Then, inside that folder (e.g., _Downloads_), zip **Saves** and **mods** separately - and that’s it, they’re ready to be imported into the new version - **Saves.zip** and **mods.zip**.

⚠️ It’s important that your mods and saves match the version of the game you’re importing them into.

-  ✅ **After creating an instance, you can add more mods (one by one)**  
Mod uploads are located in the general settings section. Mods are added individually.  
Required structure:  
`ModName.zip → mod.info, media, scripts`

-  ✅ **After creating an instance, you can upload a layout controls file**  
To back up your layout controls:  
Go to `Manage Storage → instances → Project Zomboid → game → controls`  
Copy **controls.json** outside (e.g., into _Downloads_).  
Then zip the file — the resulting ZIP is ready to be imported into the new version.

-  ✅ **Added TURNIP_bbdd688 driver (for the ZINK renderer)**  
This is a Mesa 25.x version (Snapdragon 7xx). Added for variety.

-  ✅ **Added TURNIP_bbdd688_8gen2 driver (also for ZINK)**  
Similar to the previous one, but works only on **Snapdragon 8 Gen 2 devices**.  
Its sole purpose: fixing screen flickering after updating to _HyperOS 3.x.x_.

-  ✅ **Updated button outline style**  
The outline is now thinner and softer in color, improving visibility on very bright and very dark backgrounds.

---

## [1.3.3](https://github.com/udarmolota/zomdroid/releases/tag/v1.3.3) - 2026-02-11

**Build 42.13 can run!**

🛑If you come from b42.11 or earlier this build requires a clean installation, not just an app update 🛑

-  ✅ **B42.13 can run (b42.13.X).**

⚠️This is a very early and somewhat rough version of **Zomdroid** with **42.13** support. It hasn’t been fully tested yet, so I’d really appreciate feedback and bug reports (please include your device model, RAM, and the exact 42.XX.X build you’re using).  
Testing so far was done only with 42.13 on a gamepad.

**Note:**  
Build 42 generally runs only on **Snapdragon 7 Gen 3 and above (ZINK + Freedreno)**.  
If you have a flagship **Dimensity** device, check the **ANGLE** option in Developer Settings — it should appear greyed out. Do not try to enable it system‑wide. If you use the _Activity Launcher_ app and can enable ANGLE only for Zomdroid, then you can try running b42 with the GL4ES renderer. The game may launch with these settings. This definitely worked on builds up to 42.11; 42.13 does not work that way.

⚠️All actions listed above are done at your own risk. If you’re unsure about something, it’s better not to change it — or ask first.

To create a new instance with build 42.13, you don’t need any "native libraries" — they are already included in this version of the game.  
You only need the Linux version of the game files (you must own the game on Steam/GOG). You can download it on PC via **DepotDownloader** or via **Termux** on the phone.  
Select **42.12+** template for creating a new instance.

⚠️ **Known issues in 42.13 (and partially 42.12)**

 - Multiplayer exists in 42.13 and may work, but the gamepad menu cannot open the built-in keyboard for entering username/password. Because of this, server connections may fail.

 - With the _ZINK_ZFA_ renderer, the character’s “cone of vision” (the light beam showing where the character is looking) disappears.  
Prefer _ZINK_OSMESA_ — everything works correctly there.

 - In character creation, the d‑pad has issues; some options must be selected by touch.

 - Sandbox settings are problematic in fields where you need to type numbers manually.
1. Save a new template — it will be named New.
2. Then go to:  
`Manage Storage → instances → Project Zomboid → Zomboid → Sandbox presets`  
Find _New.cfg_, edit it manually, and save it.  
Ideally, rename it to something like _MyApocalypseSandbox.cfg_, because every new template will also be named _New.cfg_, and they may overwrite each other if you don’t rename them.  
Each sandbox option in the file has a fairly detailed explanation next to it.

🛑**Important**  
The developers have stated that saves from earlier builds are not compatible with 42.13.  
The same applies to mods — look specifically for mods made for 42.13.

---

## [1.3.2](https://github.com/udarmolota/zomdroid/releases/tag/v1.3.2) - 2026-02-06

**Build 42.12 can run!**

**It's a small additional feature to [v1.3.1](https://github.com/udarmolota/zomdroid/releases/tag/v1.3.1) - FMOD update for making 42.12 run with ZINK + FreeDreno.**

🛑This build requires a clean installation, not just an app update. If you’re not interested in these features, you may want to skip this version and wait for something more relevant to you in future updates. 🛑

-  ✅ **FMOD updated** - FMOD (Firelight Technologies’ audio engine) was updated to meet the new 42.12 requirements.
-  ✅ **Small, but nice feature for 42.12** - No need to upload native libs for this build; they are already built into the PZ game code.

---

## [1.3.1](https://github.com/udarmolota/zomdroid/releases/tag/v1.3.1) - 2026-02-03

**Java 25, Freedreno 8XX, V-button**

**UPDATE2:** Java 21/25 is splitted for GL4ES/ZINK and working on both b41 and b42. Files (apk) were updated.**

**UPDATE:** This build is not good for b41. Will be a new release for both.**

Special thanks to @LeHiepDuy for contributing to this version.

### **🛑This build requires a clean installation, not just an app update. If you’re not interested in these features, you may want to skip this version and wait for something more relevant to you in future updates. 🛑**

- **✅ Added Java 25**  
 Java in the app is now split into two versions: Java 21 for using the GL4ES renderer (mostly for B41) and Java 25 for using Zink (mostly for B42). Java 25 offers better optimization and improved RAM handling.

- **✅ Added experimental Freedreno drivers** for Snapdragon 8 Gen 3 / 4 / 5 / Elite devices  
Enables the ZINK + Freedreno combo (best for b42).  Listed as **FREEDRENO_8XX_Expr** (by whitebelyash - Turnip_A8XX_v22). Crashes when opening the map on Build 42.11 using Zink + FreeDreno are now gone. It’s highly recommended to include Android libraries (located in `/android/arm64-v8a` folder) from build 42.12 for this to work properly (_libLighting64.so, libPZClipper64.so, libPZPathFind64.so, libPZPopMan64.so_).

⚠️The drivers are still under development and may affect device stability. Please use them responsibly and at your own risk.

- **✅ Added the “V”** button  
When using a gamepad or virtual gamepad, the V‑button allows you to hide on‑screen controls during gameplay. If you’re on an old save and don’t see the button, you can create one manually: add a new **MNK**‑type button and bind it to **UI_TOGGLE_OVERLAY**.

---

## [1.3.0](https://github.com/udarmolota/zomdroid/releases/tag/v1.3.0) - 2026-01-22

**JVM Args & Tap‑to‑Open Menus**

Today's update is brought to you by @Wakort.

- Added an option for advanced users to enter custom Java parameters: `-Xmx` (maximum heap), `-Xms` (initial heap) and `-Xmn` (young generation). The release page explains them.
- Added an option to open hold‑menus with a simple tap: a toggle on certain buttons. When enabled, a simple tap on the button will behave as if the button was long‑pressed.
- Additionally, we now provide two APK builds: a regular version and a debug-mode version (requested by several players).

---

## [1.2.9.v5](https://github.com/udarmolota/zomdroid/releases/tag/v1.2.9.v5) - 2026-01-08

**First release in 2026**

- **Fixed Freedreno driver access issue:**  
The Freedreno driver is now accessible to all users. However, just like the other drivers, it may not be supported on every device. Proper driver support is available only on Adreno‑based smartphones in the 6xx–7xx series.

 - **Updated wiki with new explanations:**  
 The wiki has been expanded with clearer information about available drivers, renderers, and the role of native libraries in multiplayer functionality.

 - **Minor performance optimizations:**  
 Added JNI name caching in the Java emulation layer, so repeated calls no longer re‑resolve method names and instead pull them directly from cache — this reduces memory overhead and makes native lookups slightly faster, especially on weaker devices.

---

## [1.2.9.v4](https://github.com/udarmolota/zomdroid/releases/tag/v1.2.9.v4) - 2025-12-24

**Christmas mini update**

🎄Many of you are celebrating Christmas today, so I wanted to ship a small but nice “gift” update.

 - **Multiplayer:** fixed crashes when trying to connect to a server (b41.78).

 - **On-screen controls:** added a high-contrast outline to the buttons, so they don’t blend into very bright in-game scenes.

---

## [1.2.9.v2](https://github.com/udarmolota/zomdroid/releases/tag/v1.2.9.v2) - 2025-12-14

**Xbox Controller Support**

Added support for Xbox controllers

If your Xbox controller is not automatically recognized by the launcher, please use the Mapping function in Settings to configure it manually.

---

## [1.2.9](https://github.com/udarmolota/zomdroid/releases/tag/v1.2.9) - 2025-12-05

**Java 21 update**

New launcher version is out with one single change — we've upgraded from **Java 17** to the newer **Java 21**.

---

## [1.2.8](https://github.com/udarmolota/zomdroid/releases/tag/v1.2.8) - 2025-11-15

**On-Screen Layout to File + Minor Fixes**

**✅ Save your custom on-screen button layout to a separate file _controls.json_**

**✅ Fixed bug where some devices incorrectly detected the right stick as the left one**

**✅ Improved detection of the D-pad on Switch 2 Pro gamepads**

**🔧 Minor fixes and overall stability improvements**

**📁 About On-Screen Controls Saving**

All layout changes are saved _automatically_ to a file:  
`instances → Project Zomboid → game → controls → controls.json`

Before uninstalling the app:

1. Back up the **controls** folder with the file to your device
2. After installing the new version and creating a new game instance, copy the folder back to the same path
3. Only then open the button editor (if needed)

---

## [1.2.6](https://github.com/udarmolota/zomdroid/releases/tag/1.2.6) - 2025-11-02

**Physical keyboard support + another feature**

**🚀 Release Highlights**

This version introduces two major features:

 - Detection of physical keyboard and mouse
 - Extended functionality for physical gamepads via customizable on-screen buttons

**🧩 Details**

The launcher now detects connected keyboards and automatically enables PC-style layout in-game. For best stability, it's recommended to connect your keyboard and mouse before launching the game. Hotplug support is experimental and may behave inconsistently.

If you're playing with a physical gamepad but need more control options, you can open the Controls Editor and create new MNK-type buttons mapped to existing keyboard keys. These MNK buttons will remain visible even when a gamepad is connected. For example, you can add Zoom+ / Zoom− buttons mapped to KEY_EQUAL / KEY_MINUS.

**⚠️ Known Limitations**

 - Avoid changing connected devices while the game is running.
 - In rare cases, plugging/unplugging devices during gameplay may distort the screen image. If this happens, simply turn the screen off and back on — this usually resolves the issue.
 -  No chat typing yet.

**📦 Installation Instructions**

If you want to preserve your game progress, mods, and settings, make sure to back up the following via Zomdroid:

`Mods/`  
`Saves/`  
`options.ini`

For best results, install this version cleanly, not over an existing installation.

**UPDATED to v1.2.6.v3 with fix for lagging and auto-attacking bug.**

---

## [1.2.4.v5](https://github.com/udarmolota/zomdroid/releases/tag/v1.2.4.v5) - 2025-10-21

**Minor fixes**

- **Onscreen buttons only** switch.
 - Fixed issue where bindings were cleared during control editing.

---

## [1.2.4.v2](https://github.com/udarmolota/zomdroid/releases/tag/v1.2.4) - 2025-10-17

**Multiplayer**

This update introduces two major improvements:

- Fix for missing on-screen buttons on MIUI-based smartphones.
- Multiplayer support for game instances.

🎮 Multiplayer Setup Instructions

To enable multiplayer, users must manually upload native libraries when adding a new game instance.

Requirements:

- Native libraries must be in ZIP format, just like the game archive.
- These libraries can be found in Project Zomboid version 42.12 for Linux, inside the android folder.
- ⚠️ Not all libraries from that folder are compatible with build 41.

✅ Required Libraries for Multiplayer:

Only the following two files are needed:

```
libRakNet64.so
libZNetNoSteam64.so
```

- Package them into a .zip archive.
- Upload the archive using the new launcher interface during instance creation.

> 🟢 Note: Uploading native libraries is optional. If you don't need multiplayer, you can skip this step.

⚠️ Important Notes

- Make sure to select the correct game version when creating a new instance.
- Multiplayer is only supported on build 41.

---

## 1.2.4 - 2025-10-13

**Native libraries from Build 42.12, gamepad improvements**

### Added
**🛠 Fixes**
- Integrated some error fixes by @Wakort (v1.2.2), improving overall stability and compatibility.

**🎮 Gamepad Enhancements**
- Integrated extended gamepad support for broader device compatibility (from v1.2.3.v2).
- Integrated mapping configuration now persists after exiting the game (from v1.2.3.v2).

**🚀 Native Library Integration**
- Added native libraries from Project Zomboid developers (PZ build 42.12).
- Significant performance improvements, especially on build 42.
- Faster loading times and smoother gameplay experience.
- Known issue: crash occurs when opening the map on Build 42.8 and above

---

## [1.2.3.v2](https://github.com/udarmolota/zomdroid/releases/tag/v1.2.3.v2) - 2025-09-29

**Extended gamepad trigger support**

### Added
- **Extended gamepad support for triggers (LT/RT).**  
  The launcher now correctly handles triggers regardless of how the device reports them:
  - as **axes** (`AXIS_LTRIGGER` / `AXIS_RTRIGGER`, or fallbacks like `Z`/`RZ`, `BRAKE`/`GAS`);
  - or as **buttons** (`KEYCODE_BUTTON_L2` / `KEYCODE_BUTTON_R2`).

- **LT/RT mapping in the setup wizard.**  
  The mapping wizard now includes dedicated steps for LT and RT, allowing proper configuration even when a device only sends button events.

- **Persistent custom mapping.**  
  User-defined layouts are saved in `SharedPreferences` and automatically loaded at startup, so mappings no longer reset after exiting the game.

### How it works
- We **normalize trigger input** to the standard GLFW layout:  
  - **Analog triggers** are mapped to axes `a4` (LT) and `a5` (RT).  
  - If a device only reports **buttons (L2/R2)**, we **synthesize axis values**: press → `1.0`, release → `0.0`.  
- This ensures the game always sees the expected axes, regardless of controller quirks.

### Changed
- The mapping wizard now runs through 12 steps (added LT/RT).  
- Saved mapping format expanded with dedicated slots for LT/RT, but remains backward-compatible.

### Notes
- D-Pad logic remains unchanged (future improvements planned separately).  

### Troubleshooting
- If triggers feel unresponsive or behave incorrectly (e.g. bound to the right stick):
  1. Restart the mapping wizard and reassign LT/RT.  
  2. Confirm that custom mappings are auto-loaded at launcher startup.  
  3. If issues persist, please provide your gamepad model and raw axis log output.

### Thanks
- Huge thanks to testers for logs and reports — they made it possible to build a flexible trigger conversion layer.

---

## [1.2.3](https://github.com/udarmolota/zomdroid/releases/tag/1.2.3) - 2025-09-15

**Gamepad mapper patch (removed GUIDE)**

This is a fork of a fork.  
Most of the work was done by @liamelui and @shimux0.  
I only removed the GUIDE button mapping to improve compatibility with common gamepads.

---

## 1.2.0 - 2025-09-14

**Initial release with basic gamepad support**

### Added
- Initial release with basic gamepad support by @shimux0.  
- Default mapping for standard Android-compatible controllers.
