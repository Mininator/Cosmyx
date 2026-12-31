# Cosmyx
**Cosmyx** is a Fabric mod that allows you to import your **Blockbench models** + **Textures!** For different body parts.

![Fabric_Available](https://cdn.modrinth.com/data/cached_images/513035d1231a86dff137c74e04a5e64633593f10.png)

![Menu Home](https://cdn.modrinth.com/data/cached_images/460e603d0dfe7b91a0c90c31e90a7f7b12ed2112_0.webp)

## How to use it?

1. Create your model in **Blockbench** and export it as a `.bbmodel` file with its texture (`.png`).
2. Open the Cosmyx menu:
   - **Options → Skin Customization → Cosmetics button**, or
   - Press the **K** key, or
   - Click the configuration button in **Mod Menu**.
3. Click on the folder for the desired body part (head, torso...) and copy your model and its texture into it.
4. Return to the game, click **Refresh**, select your cosmetic, and it will appear on your player.

To add an icon and a description, place an `icon.png` (or `pack.png`) file and a `description.txt` file next to the model.

- To learn more about the tutorial, you can visit the [Wiki](https://github.com/Mininator/Cosmyx/wiki)

### Example of how your model's folder should look

```text
myhat/
   ├── model.bbmodel
   ├── texture.png
   ├── icon.png              (optional)
   └── description.txt       (optional)
```

## Screenshots

![Screenshots1](https://cdn.modrinth.com/data/cached_images/48d77af01ffcbf1602bd196389c228072f2015bd.png)


## ❓ FAQ

<details>
<summary>Do I need to install the mod on the server?</summary>

No. Cosmyx is a **client-side mod**. You can use it on any server without installing anything on the server.

</details>

<details>
<summary><b>Are there any size limitations?</b></summary>

Yes: a maximum of 128 cubes per model, a maximum texture size of 512 KB, and a maximum resolution of 512x512 pixels.

</details>

<details>
<summary><b>My cosmetic is animated, does it work?</b></summary>

Yes. Animations created in Blockbench's *Animate* tab are played in-game, either in a loop, once, or frozen at the end, depending on your settings. **Molang** expressions are not supported.

</details>

<details>
<summary><b>My cosmetic doesn't appear in the list, what should I do?</b></summary>

- Make sure it is in the correct folder (for example, `cosmetics/head/` for a hat).
- Make sure it contains a `.bbmodel` file and a `.png` texture.
- Click **Refresh** in the menu, or use the `/cosmetic refresh` command.
- Rename your folder and avoid using the name of a body part. For example, avoid `cosmetics/head/head` or `cosmetics/torso/torso`, and choose a name like `cosmetics/head/myhat` instead.

</details>



All rights reserved © Mininator. The source code is available on [GitHub](https://github.com/Mininator/Cosmyx/blob/Home/LICENSE), but it cannot be republished or modified without permission. If you mention Cosmyx (video, modpack, article...), please credit it as **"Cosmyx by Mininator"**.

