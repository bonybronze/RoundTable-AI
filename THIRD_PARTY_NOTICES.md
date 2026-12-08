# Third-Party Notices & Attributions

This document lists third-party components, libraries, and asset notices used by **RoundTable AI (AIFriend)**.

---

## 1. Live2D Cubism SDK Core (Not Redistributed in Git Source)

- **File**: `core/live2d/src/main/assets/live2d/core/live2dcubismcore.min.js` (excluded from Git via `.gitignore`)
- **Copyright**: Copyright © Live2D Inc. All rights reserved.
- **License**: Live2D Proprietary Software License Agreement (https://www.live2d.com/en/sdk/license/)
- **Notice**:
  The Live2D Cubism Core library is proprietary software of Live2D Inc. Per the Live2D Proprietary Software License Agreement, Redistributable Code may be distributed only as compiled/integrated parts of an Application and is **not** hosted in this public source repository. Contributors building from source should follow [core/live2d/src/main/assets/live2d/core/README.md](core/live2d/src/main/assets/live2d/core/README.md) to supply their own licensed copy locally.
- **Trademark Notice**: "Live2D" and "Cubism" are trademarks of Live2D Inc. This project complies with Live2D's General / Individual Creator terms (see https://www.live2d.com/en/download/cubism-sdk/).

---

## 2. PixiJS (`v6.5.10`)

- **File**: `core/live2d/src/main/assets/live2d/lib/pixi.min.js`
- **Copyright**: Copyright (c) 2013-2023 Mathew Groves, Chad Engler
- **License**: MIT License

```text
Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

---

## 3. pixi-live2d-display (`v0.4.0`, Cubism 4 bundle)

- **File**: `core/live2d/src/main/assets/live2d/lib/cubism4.min.js`
- **Copyright**: Copyright (c) 2020 guansss
- **Repository**: https://github.com/guansss/pixi-live2d-display
- **License**: MIT License

```text
Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

---

## 4. Built-in Live2D Models (`core/live2d/src/main/assets/live2d/model_*`)

- **Directories**: `model_claude/`, `model_deepseek_fish/`, `model_gemini_star/`, `model_grok_ani/`, `model_qwen/`
- **Format**: Live2D Cubism MOC3 (version 5)
- **Origin & Attribution**:
  All bundled Live2D models are original/project-created models for RoundTable AI (see each folder's `source.txt`). No official Live2D Inc. sample models (such as Haru or Hiyori) are distributed. Character themes are inspired by AI model personas and are not official brand mascots of DeepSeek, Google Gemini, or Anthropic Claude.

---

## 5. Three.js (`v0.170.0`)

- **Files**: `core/vrm/src/main/assets/vrm/lib/three.module.min.js`, `GLTFLoader.js`, `BufferGeometryUtils.js`
- **Copyright**: Copyright © 2010-2024 three.js authors
- **Repository**: https://github.com/mrdoob/three.js
- **License**: MIT License

```text
Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

---

## 6. `@pixiv/three-vrm` (`v3.6.1`)

- **File**: `core/vrm/src/main/assets/vrm/lib/three-vrm.module.min.js`
- **Copyright**: Copyright (c) 2019-2024 pixiv Inc.
- **Repository**: https://github.com/pixiv/three-vrm
- **License**: MIT License

```text
Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```


---

## 7. Blood on the Clocktower / 《血染钟楼》（《染·钟楼谜团》）非官方同人声明

- **Original Game**: *Blood on the Clocktower*（中文常见称呼《血染钟楼》，官方中文版名称《染·钟楼谜团》）
- **Designer & Copyright Holder**: **Steven Medway** & **The Pandemonium Institute (TPI)**
- **Mainland China Official Publishing Partner**: **集石桌游（Gstone）** × **The Pandemonium Institute**
- **Notice**:
  The `feature:clocktower` and `ui:clocktower` modules in RoundTable AI are an unofficial, non-commercial, fan-made software implementation of the game mechanics for AI reasoning experimentation and personal learning. This project is not affiliated with, endorsed by, or licensed by The Pandemonium Institute, Steven Medway, or Gstone, and does not distribute any official artwork or copyrighted media assets. All game trademarks, characters, scripts, and copyrights belong to their respective owners.
