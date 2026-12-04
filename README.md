# PaintingZoom — SAO Painting Helper

A lightweight standalone Java tool that attaches to a running **Sword Art Offline (`saomod-0.4.6.jar` / NeoForge 26.2)** client and enhances the in-game Painting Easel screen—without installing a mod JAR into `mods/`.

## Features
- **Cursor-Centered Zoom (`+` / `-` & Scroll Wheel):** Press `+` / `-` (or scroll your mouse wheel when no text box is focused) to zoom in and out (`4°–50°` FOV, `1.25x` per step) anchored on where your mouse cursor is on the canvas.
- **Pixel-Art Grid (`Grid: OFF / ON`):** Adds a toggle button below the top-right hint (`Tab: tools +/-: zoom`) that projects a pixel-art grid directly onto the 3D easel canvas (with brighter lines every 8 pixels).
- **Translucent Image Overlay:** Paste pixel JSON from the [SAO TrashWiki Painting Converter](https://sao.trashwiki.com/painting/) to project a GPU-accelerated semi-transparent reference image onto the canvas (smooth even at 128×128).
- **Minecraft Process Picker:** Pick which running Minecraft/Java instance to attach to from the dropdown (with **Refresh**), or let it auto-select on launch.
- **Auto-Uninject & Hot Reload:** Closing the **PaintingZoom** window automatically removes the transformer and restores the original SAO classes in-game. You can also rebuild and click **Inject / Reload** without restarting Minecraft.

---

## Requirements
- **Java 25 JDK** (needs `jdk.attach` from a JDK, not a JRE-only runtime)
- **Minecraft (NeoForge 26.2)** running **Sword Art Offline `0.4.6`**

---

## How to Use

### Windows
1. If you downloaded a `.zip`, **extract the entire ZIP folder** first (do not run directly inside the ZIP preview).
2. Launch **Sword Art Offline** (Minecraft).
3. Double-click **`PaintingZoom.jar`** or **`Inject-PaintingZoom.bat`**.
4. The **PaintingZoom** window opens, detects your Minecraft process (or lets you pick it from the dropdown), and attaches (`Status: Injected & Active`).
4. Open any **Painting Easel** in-game:
   - Hover over the canvas and press **`+` / `-`** or use the **mouse scroll wheel** to zoom toward your cursor.
   - Click **`Grid: OFF`** at the top right to toggle the pixel-art grid.
5. When you are done, just **close the PaintingZoom window** (or click **Uninject**) to cleanly restore the game.

### macOS & Linux
1. Launch **Sword Art Offline** (Minecraft).
2. Run from a terminal using a **Java 25 JDK**:
   ```bash
   java -jar PaintingZoom.jar
   ```
3. If auto-detection does not find the process, pass the Minecraft PID manually:
   ```bash
   java -jar PaintingZoom.jar <pid>
   ```

### Headless / CLI Mode
To inject without opening the GUI:
```bash
java -jar PaintingZoom.jar --cli
# or with an explicit PID:
java -jar PaintingZoom.jar --cli <pid>
```

---

## Using the Image Overlay
1. Open the [SAO TrashWiki Painting Converter](https://sao.trashwiki.com/painting/).
2. Drag & drop or upload any **PNG, JPG, or WebP** image.
3. Select the matching **Canvas Size** (`Square`, `Small`, `Wide`, `Tall`, `Large`, `Sign`), **Resolution** (`Normal` or `Fine`), and **Image Fit** (`Contain`, `Cover`, `Stretch`).
4. Click **Copy Overlay JSON**.
5. In the **PaintingZoom** window, click **Paste JSON**.
6. Use **Show Overlay** and the **Opacity** slider (`10%–90%`) to adjust visibility live on your in-game canvas. Click **Clear** to remove the overlay.

---

## Building From Source (Windows)
Run **`Build.bat`** inside this folder to compile `src\paintzoom\*.java` and package `PaintingZoom.jar`.
