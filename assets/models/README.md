# On-device models

Place the `.tflite` model files for LunarisMarkup here. The app looks for these exact names (see `src/org/lunaris/markup/ai/Models.kt`):

| File | Task |
|---|---|
| `sensitive_regions.tflite` | Detects regions to blur (faces, text) |
| `inpaint.tflite` | Object removal fill |
| `ocr.tflite` | Text recognition |

A missing file is safe: the matching feature does nothing and the app keeps working.
