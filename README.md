# <img src="assets/icon/drscan_icon.png" width="44" height="44" align="center" alt=""> DRScan: diabetic retinopathy grading

<p align="center"><img src="docs/assets/drscan-retina-lens-hero.png" alt="DRScan retinal lens hero banner for explainable diabetic retinopathy screening" width="900"></p>

This project trains an EfficientNet-B0 model to classify fundus photographs into diabetic retinopathy grades 0–4. It uses the Python virtual environment in `venv/` and the NVIDIA GPU through CUDA-enabled PyTorch.

## App icon assets

The editable master vector, transparent Android foreground vector, and 1024 × 1024 PNG are in `assets/icon/`. The same artwork is exported for the Windows app in `windows-app/assets/icon.ico` and `windows-app/assets/icon.png`, and for Android launcher resources under `android-app/app/src/main/res/`. The 512 × 512 store artwork is `assets/icon/playstore_icon.png`.

The design geometry and colors are maintained in `assets/icon/generate_icons.py`. To regenerate the SVG masters, PNG, ICO, favicon, and Android density/adaptive-icon bitmap assets after changing that source, run this from the project root with Python and Pillow installed:

```powershell
python .\assets\icon\generate_icons.py
```

Then rebuild each client from the project root:

```powershell
cd .\windows-app
npm run dist:win

cd ..\android-app
.\gradlew.bat assembleDebug
```

## Current model checkpoint

`models/drscan_effnet_b0.pth` contains the weights saved from **epoch 12**, selected because it had the highest validation quadratic weighted kappa (QWK).

- **Validation accuracy:** 78.42% at epoch 12
- **Validation QWK:** 0.853872 at epoch 12

These are results on the validation split, not a final held-out test score or a guarantee for a new image. Epoch 20 had a higher validation accuracy (79.78%) but a lower QWK (0.828114), so epoch 12 remains the saved checkpoint because training selects by QWK.

## Project layout

```text
DRScan/
├── data/
│   ├── train.csv                 # id_code, diagnosis (grades 0–4)
│   ├── train_images/             # original .png fundus images
│   ├── processed/                # preprocessed 384×384 .png images
│   ├── train_split.csv           # training rows
│   ├── val_split.csv             # validation rows
│   └── test_split.csv            # held-out test rows
├── src/
│   ├── test_gpu.py               # verifies CUDA and a GPU tensor operation
│   ├── preprocess.py             # image preprocessing and data splitting
│   └── train.py                  # EfficientNet-B0 training
├── models/
│   └── drscan_effnet_b0.pth       # best validation-QWK checkpoint
├── backend/
│   └── main.py                    # FastAPI prediction and scan-history API
├── android-app/                   # Fully offline Android application (Compose)
│   └── app/src/main/assets/        # Exported ONNX model and CAM classifier weights
├── windows-app/                    # Windows desktop client
├── src/export_mobile.py            # PyTorch to mobile ONNX export and parity check
└── results/
    ├── preprocessing_examples.png
    ├── training_log.csv
    └── training_curves.png
```

## Tools and libraries

DRScan has three parts with separate runtime requirements: Python for data preparation, model training and the optional development API; Node.js/Electron for the Windows desktop app; and Java/Android SDK for building the Android app. The installed Windows app and Android app run their bundled ONNX model locally and do not need the Python training environment.

### Install the project tools on Windows

Open PowerShell. Install the machine-level tools with `winget` (run each command once):

```powershell
winget install --id Python.Python.3.11 --exact
winget install --id OpenJS.NodeJS.LTS --exact
winget install --id EclipseAdoptium.Temurin.21.JDK --exact
```

After installation, close and reopen PowerShell so its `PATH` sees the new tools. Check them with:

```powershell
py -3.11 --version
node --version
npm --version
java -version
```

For Android builds, install Android Studio from the official Android developer site. In Android Studio, open **Tools → SDK Manager** and install **Android SDK Platform 36**, **Android SDK Build-Tools 36.0.0**, and **Android SDK Platform-Tools**. The Android Gradle wrapper downloads the Gradle version declared by the project automatically; no separate Gradle installation is needed. `adb` is included in Platform-Tools.

If `winget` is unavailable, install Python 3.11, Node.js LTS, and Temurin JDK 21 using their official Windows installers. Android Studio and the Android SDK are installed through Android Studio's SDK Manager.

### Create or refresh the Python environment

From the project root in PowerShell, create the local virtual environment and install the recorded packages:

```powershell
py -3.11 -m venv .\venv
.\venv\Scripts\Activate.ps1
python -m pip install --upgrade pip
python -m pip install -r .\requirements.txt
```

`requirements.txt` is the complete pinned environment snapshot. It contains direct project dependencies and their installed dependencies, including notebook tools. To install only the direct Python libraries used by DRScan into a fresh environment (and omit notebook extras), use:

```powershell
python -m pip install torch==2.5.1 torchvision==0.20.1 torchaudio==2.5.1 --index-url https://download.pytorch.org/whl/cu121
python -m pip install timm scikit-learn numpy pandas opencv-python pillow albumentations grad-cam matplotlib seaborn tqdm onnx onnxruntime onnxscript fastapi uvicorn python-multipart kaggle
```

The first command installs PyTorch 2.5.1 with CUDA 12.1 runtime wheels for GPU training. An NVIDIA driver capable of running CUDA 12.1 is required to use the GPU; the driver is checked with `nvidia-smi`. The built Windows desktop app itself uses CPU inference and does not need CUDA.

### Windows app JavaScript packages

From PowerShell, install the exact dependency versions recorded in `windows-app/package-lock.json`, then build the Windows installer:

```powershell
cd .\windows-app
npm ci
npm run dist:win
```

Use `npm ci` for a clean, lockfile-based install. It installs both the app libraries and the build tools listed in `package.json`. The installer is written to `windows-app\release\`.

### Android build libraries

The Android app's libraries are declared in `android-app/app/build.gradle.kts`; Gradle fetches them during sync/build. With JDK 21 and Android SDK Platform 36 installed, build from PowerShell:

```powershell
cd .\android-app
.\gradlew.bat assembleDebug
```

For Android Studio, open the `android-app` folder and let Gradle sync. The resulting debug APK is `android-app\app\build\outputs\apk\debug\app-debug.apk`.

### What each library or tool is for

| Library or tool | Used in | Purpose |
|---|---|---|
| Python 3.11 | Data, training, export, development API, Windows packaging | Runs the project scripts and isolated Python inference-service build. |
| pip / `requirements.txt` | Python environment | Installs and pins Python packages for repeatable setup. |
| PyTorch (`torch`) | Training, model export, development API | Defines, fine-tunes, evaluates, and loads the neural network; CUDA wheels enable GPU training. |
| `torchvision`, `torchaudio` | Python environment | PyTorch companion packages installed with the CUDA-enabled PyTorch build; this project does not directly use audio processing. |
| `timm` | Training, export, development API | Supplies the EfficientNet-B0 architecture and pretrained initialization. |
| `numpy` | Preprocessing, training, export, APIs | Numerical arrays, image tensors, and probability calculations. |
| `pandas` | Preprocessing, training, export | Loads annotation/split CSV files and handles tabular labels and metrics. |
| `opencv-python` | Preprocessing, training, export, development API | Reads, crops, resizes, adjusts, and saves fundus images. |
| `pillow` | Python image utilities | General Python image decoding/encoding support used by image-related dependencies. |
| `albumentations` | Python environment | Image-augmentation library available for training experiments; the current `train.py` performs its augmentations with OpenCV directly. |
| `scikit-learn` | Preprocessing, training | Stratified dataset splitting and classification metrics such as quadratic weighted kappa. |
| `grad-cam` | Development API | Generates CAM focus maps from the PyTorch model. |
| `matplotlib`, `seaborn` | Training/results | Creates training curves and charts. |
| `tqdm` | Preprocessing, training | Displays progress bars while processing images and training epochs. |
| `onnx` | Model export | Checks and represents the exported model in the ONNX format. |
| `onnxruntime` | Windows packaged backend, export verification | Runs the exported model on CPU and compares ONNX predictions with PyTorch. |
| `onnxscript` | Model export | Provides ONNX graph translation/export support for PyTorch. |
| `fastapi` | Development and packaged local API | Defines the local prediction and scan-history HTTP API. |
| `uvicorn` | Development and packaged local API | Serves the FastAPI application. |
| `python-multipart` | Development and packaged local API | Parses uploaded image files and form fields in prediction requests. |
| `kaggle` | Dataset acquisition | Downloads datasets from Kaggle after the user configures Kaggle API credentials. |
| `jupyter`, `ipykernel` | Optional analysis | Provides notebooks and a Python kernel for exploratory analysis; neither is required to run the apps or training scripts. |
| Node.js LTS, npm | Windows app | Runs the JavaScript toolchain and installs the Windows UI/build dependencies. |
| React, React DOM | Windows app | Builds the desktop application's component-based user interface. |
| Electron | Windows app | Hosts the web UI in a native Windows desktop application. |
| Vite, `@vitejs/plugin-react` | Windows app | Compiles and bundles the React interface. |
| Electron Builder | Windows app | Packages the desktop app as a Windows installer. |
| Tailwind CSS, PostCSS, Autoprefixer | Windows app | Supplies and processes the app's utility-based styles. |
| Framer Motion | Windows app | Adds interface transitions and animations. |
| Lucide React | Windows app | Provides interface icons. |
| jsPDF | Windows app | Creates downloadable PDF scan reports. |
| Concurrently, `wait-on` | Windows development | Starts the UI and desktop shell together and waits for the UI server during development. |
| Temurin JDK 21 | Android build | Runs the Android Gradle build. |
| Android Studio, Android SDK Platform 36, Build-Tools 36.0.0, Platform-Tools (`adb`) | Android build/install | Provides Android project tools, compile/build tools, and USB device installation/debugging. |
| Gradle Wrapper 8.11.1 | Android build | Downloads and runs the project's pinned Gradle build version. |
| Android Gradle Plugin 8.9.2 | Android build | Builds, packages, and signs the Android application. |
| Kotlin 2.1.20 and Compose compiler plugin | Android app | Implements the Android application's logic and Jetpack Compose UI. |
| Jetpack Compose Material 3 and Material Icons | Android app | Builds the native Android screens, controls, and icons. |
| AndroidX Core, Activity Compose, Lifecycle | Android app | Supplies Android compatibility helpers, Compose activity hosting, and lifecycle-aware state. |
| Navigation Compose | Android app | Handles navigation between the Android app screens. |
| Room 2.7.1 | Android app | Stores scan metadata in a local SQLite database. |
| ONNX Runtime Android 1.23.2 | Android app | Runs the exported DRScan model directly on the phone, offline. |
| KAPT | Android build | Generates Room database code from Kotlin annotations. |

The Android and Windows dependency versions are declared in their Gradle and npm manifests. The Python package versions are recorded in `requirements.txt`; `pip` may also install the transitive packages required by those libraries.

## Run order

Open **PowerShell** and change to the project folder. Since the Desktop folder may be redirected, use the path where `DRScan` is located. For this setup:

```powershell
cd "$HOME\Desktop\DRScan"
```

Activate the existing virtual environment and verify that the NVIDIA GPU is available:

```powershell
.\venv\Scripts\Activate.ps1
python .\src\test_gpu.py
```

The GPU check should print `CUDA available: True` and the RTX 4050 name. If PowerShell says script execution is disabled, run this command in that PowerShell window, then activate again:

```powershell
Set-ExecutionPolicy -Scope Process -ExecutionPolicy Bypass
```

### 1. Prepare images and split the dataset

Make sure `data\train.csv` and the original `.png` files in `data\train_images\` are present. Then run:

```powershell
python .\src\preprocess.py
```

This checks that each CSV `id_code` has a matching image; crops the dark border; resizes images to 384×384; applies Ben Graham contrast preprocessing (subtracting a Gaussian-blurred image); and saves the result under `data\processed\` with the original filename. It then makes deterministic, diagnosis-stratified train/validation/test splits with seed 42 (80%/10%/10%) and writes the three split CSV files. A progress bar shows image processing status. Five before/after examples are saved to `results\preprocessing_examples.png`.

Run preprocessing before training whenever you replace the source images or labels. Training reads the processed images and the train and validation split CSVs. The test split is held back for a later final evaluation and is not used for training or model selection.

### 2. Train EfficientNet-B0

After preprocessing finishes successfully, run:

```powershell
python .\src\train.py
```

The training script confirms CUDA availability and prints the GPU name before training. It fine-tunes pretrained EfficientNet-B0 for 20 epochs at 384×384 using batch size 16, ImageNet normalization, training-only flips/rotation/brightness-contrast augmentation, class-weighted cross-entropy, AdamW at learning rate 0.0001, a cosine learning-rate schedule, and mixed precision. On Windows it uses `num_workers=0`. If a CUDA out-of-memory error occurs during the batch-size preflight, it retries with batch size 8.

After each epoch, the script reports training loss, validation loss, validation accuracy, and validation quadratic weighted kappa (QWK). It saves the checkpoint with the highest validation QWK to `models\drscan_effnet_b0.pth`, and updates the complete epoch log and plots under `results\`.

### 3. Find the outputs

- `models\drscan_effnet_b0.pth`: best checkpoint selected by validation QWK, not necessarily the final epoch.
- `results\training_log.csv`: one row per epoch with losses, validation accuracy, QWK, and learning rate.
- `results\training_curves.png`: training/validation loss, validation accuracy, and validation QWK curves.
- `results\preprocessing_examples.png`: one before/after example for each grade.
- `data\test_split.csv`: held-out test examples; use only for final evaluation after model selection.

### Check which epoch produced the saved model

The script compares validation QWK after every epoch and saves a new checkpoint whenever an epoch beats the previous best. To see the highest QWK row in the log, run this in the activated environment from the project folder:

```powershell
python -c "import pandas as pd; d=pd.read_csv('results/training_log.csv'); r=d.loc[d.val_qwk.idxmax()]; print(r[['epoch','val_accuracy','val_qwk']])"
```

To read the epoch and QWK recorded inside the saved checkpoint:

```powershell
python -c "import torch; c=torch.load('models/drscan_effnet_b0.pth', map_location='cpu', weights_only=False); print('epoch:', c['epoch'], 'QWK:', c['val_qwk'])"
```

The checkpoint values should match the row with the highest `val_qwk` in `training_log.csv`. For the training run already completed, that was epoch 12 (QWK about 0.853872).

## Re-run from a fresh terminal

Each time you open a new PowerShell window, activate the environment again:

```powershell
cd "$HOME\Desktop\DRScan"
.\venv\Scripts\Activate.ps1
```

To rebuild the processed images/splits and then retrain, run the programs in this order:

```powershell
python .\src\preprocess.py
python .\src\train.py
```

To leave the virtual environment when finished:

```powershell
deactivate
```

## Notes

- The original image folders and `venv/` are excluded from Git by `.gitignore`; the CSV labels and split files remain trackable.
- `requirements.txt` records packages installed in the project environment. To reinstall them into an already-created environment, use `python -m pip install -r requirements.txt`.
- The training and validation metrics describe model development performance. They are not a substitute for a final, separate test-set evaluation or clinical validation.

## Windows desktop app

The Windows installer is standalone: it bundles the same EfficientNet-B0 CNN as an ONNX model and runs inference with ONNX Runtime on the CPU only. It does not need the project `venv/`, a separate Python installation, NVIDIA drivers, or CUDA. Scan history is stored in the current Windows user's DRScan app data folder. The desktop app opens its landing page first and then enters the screening workspace.

To build the installer, open PowerShell and run these commands. The build requires Python 3.11 and Node.js; Python is used only to package the local CPU inference engine. The installed app does not require Python or CUDA.

```powershell
cd "$env:USERPROFILE\Desktop\DRScan\windows-app"
npm install
npm run dist:win
```

The build script creates an isolated packaging environment, bundles the ONNX model and CPU inference service, builds the UI, and creates `windows-app/release/DRScan Setup 1.1.1.exe`. End users only need to run that installer.

## Backend API (Part 1)

The development FastAPI service in `backend/main.py` loads `models/drscan_effnet_b0.pth` once when the server starts and uses CPU-only inference. The packaged Windows app uses the separate frozen `backend/standalone.py` service with the same EfficientNet-B0 ONNX model. Predictions include the same border crop, 384×384 resize, Ben Graham contrast preprocessing, ImageNet normalization, image-quality check, and focus-map output. Development scans are stored in `backend/drscan_history.sqlite3` (override the database path with `DRSCAN_DB_PATH`).

### Start the backend

For development only, run the following commands in order. They start the service on this laptop at port 8000. Leave the server window open while using the API.

```powershell
cd "$HOME\Desktop\DRScan"
```
Explanation: change to the DRScan project folder.

```powershell
.\venv\Scripts\Activate.ps1
```
Explanation: activate the Python environment containing FastAPI, PyTorch, and CAM focus map support.

```powershell
python -m uvicorn backend.main:app --host 127.0.0.1 --port 8000
```
Explanation: start the local development API for the Windows UI.

If the terminal reports a missing Python package, install the project's recorded packages and then start the service again:

```powershell
python -m pip install -r requirements.txt
```
Explanation: install the packages recorded for the DRScan environment.

Open `http://localhost:8000/docs` in a browser to try the endpoints interactively. In the `/predict` form, choose a fundus image file and optionally provide `patient_id`, `patient_name`, and `age`.

### Endpoints

| Method and path | Purpose |
|---|---|
| `GET /health` | Returns service status and reports CPU inference. |
| `POST /predict` | Accepts multipart form data: required `image` file, optional patient ID/name/age. Returns predicted grade, probabilities, confidence, referral flag, recommendation, explanation, quality result, and CAM focus map base64 PNG. Saves the scan to SQLite. |
| `GET /history` | Lists recent saved scans. Optional `limit` (1–500) and `offset` query parameters support paging. |
| `GET /history/{id}` | Returns one saved scan, including its CAM focus map base64 image. |

Example health request:

```powershell
Invoke-RestMethod http://localhost:8000/health
```
Explanation: check that the backend is responding and see its selected device.

Example prediction request (replace the image path with a real PNG or JPEG):

```powershell
curl.exe -X POST "http://localhost:8000/predict" -F "image=@C:\path\to\fundus.png" -F "patient_id=DR-001" -F "patient_name=Example Patient" -F "age=58"
```
Explanation: upload one image and optional patient details for inference.

Example history request:

```powershell
Invoke-RestMethod "http://localhost:8000/history?limit=20&offset=0"
```
Explanation: retrieve the latest 20 scan records.

Example response shape (the probabilities and heatmap are shortened here):

```json
{
  "scan_id": 1,
  "grade": 2,
  "grade_name": "Moderate",
  "confidence_percent": 81.25,
  "probabilities": {"0": 0.02, "1": 0.04, "2": 0.8125, "3": 0.10, "4": 0.0275},
  "referable": true,
  "recommendation": "Please arrange a timely assessment with a qualified eye specialist.",
  "explanation": "The model assigned the image to grade 2 (Moderate). Grades 2–4 are flagged as referable for specialist review.",
  "image_quality": {"status": "Good", "reason": "sharpness 85.0, mean brightness 92.1/255"},
  "grad_cam_png_base64": "iVBORw0KGgo...",
  "disclaimer": "DRScan is a screening support tool and does not replace diagnosis by a qualified eye specialist."
}
```

The grade text and recommendations are model-generated screening support. They are not a medical diagnosis; a qualified eye specialist must interpret images and determine care.

The packaged desktop engine responds on a local-only port and runs the model on the CPU. Its installer includes the ONNX model and its runtime, so users do not have to start this development API manually.

The `/health` verification command is:

```powershell
Invoke-RestMethod http://localhost:8000/health
```
Explanation: verify the development API is running in CPU mode.

To stop the backend in the PowerShell window where it is running, press **Ctrl+C**.

## Fully offline Android app

The Android app runs EfficientNet-B0 through ONNX Runtime directly on the phone. It does not use the FastAPI backend and does not request internet access. It stores scan metadata in a local Room database and the source image and CAM heatmap in app-private internal storage. The app reports grade, probabilities, confidence, referable status (grade ≥ 2), image quality, the same recommendation and explanation text as the backend, and a class activation heatmap.

### Export the model for Android

From the DRScan project root in PowerShell, activate the existing environment and run:

```powershell
cd "$env:USERPROFILE\Desktop\DRScan"
.\venv\Scripts\Activate.ps1
python .\src\export_mobile.py
```

The exporter wraps the checkpoint with fixed Gaussian Ben Graham contrast enhancement and ImageNet normalization, exports an opset 17 ONNX model with logits and final convolution feature maps, writes classifier weights for the on-device CAM, and compares the exported model against PyTorch on 20 held-out test images from `data/processed/`. It copies `drscan.onnx` and `classifier_weights.json` into `android-app/app/src/main/assets/`. The export check currently reports **20/20 (100%) prediction matches**.

### Build with Android Studio

1. Open Android Studio and choose **Open**.
2. Select the `android-app` folder inside `DRScan` (for example, `C:\Users\Sanjai.S\Desktop\DRScan\android-app`).
3. If prompted, set the Gradle JDK to JDK 21. Make sure Android SDK Platform 36, Build-Tools 36.0.0, and Platform-Tools are installed, then let Gradle sync finish.
4. To build from Android Studio, choose **Build → Build Bundle(s) / APK(s) → Build APK(s)**. Android Studio will show a notification with a link to the generated APK.

You can also build the same debug APK from Android Studio's Terminal or PowerShell. Set the JDK and SDK paths, then run:

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
cd "$env:USERPROFILE\Desktop\DRScan\android-app"
.\gradlew.bat assembleDebug
```

After retraining `models/drscan_effnet_b0.pth`, run the same export command again. It overwrites the ONNX model and classifier weight asset with the new checkpoint. Rebuild the APK so the updated assets are packaged:

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
cd "$env:USERPROFILE\Desktop\DRScan\android-app"
.\gradlew.bat assembleDebug
```

The debug APK is written to `android-app/app/build/outputs/apk/debug/app-debug.apk`. It includes the ONNX model and ONNX Runtime native libraries; the packaged manifest has no Internet permission. To install it on a connected Android phone with USB debugging enabled, run `adb install -r .\app\build\outputs\apk\debug\app-debug.apk` from the `android-app` directory (Android Studio's SDK Manager installs `adb` with Platform-Tools). The first launch shows the animated welcome page; tap **Open DRScan** to enter the scanner. The app loads its model once at startup and performs scans on a background thread. Its result screen shows the measured inference time for each scan. No Android phone was connected during this build task, so a device-wide average prediction time has not been measured here.

The model produces screening support only; results are not a diagnosis. A qualified eye specialist should confirm findings and determine care.

## Test Results and Baseline Comparison

Both checkpoints were evaluated on the held-out test split (367 images). Referable DR means grade 2 or higher. Confidence intervals are percentile bootstrap intervals from 1,000 resamples. CPU timing measures the model forward pass, with 10 warm-ups followed by 100 single-image predictions.

Hardware used: **CPU:** 13th Gen Intel(R) Core(TM) i7-13650HX; **GPU:** NVIDIA GeForce RTX 4050 Laptop GPU. The ONNX artifact measured was `android-app/app/src/main/assets/drscan.onnx` (15.29 MB).

| Model | Accuracy | QWK | Macro F1 | Ref. sensitivity (95% CI) | Ref. specificity (95% CI) | Ref. precision (95% CI) | Ref. AUC (95% CI) | Parameters | .pth MB | ONNX MB | CPU avg ms | CPU median ms |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| EfficientNet-B0 | 0.7984 | 0.8996 | 0.6413 | 0.8859 (0.8321–0.9384) | 0.9312 (0.8957–0.9636) | 0.8980 (0.8496–0.9460) | 0.9795 (0.9677–0.9899) | 4,013,953 | 15.60 | 15.29 | 39.08 | 38.90 |
| Baseline CNN | 0.6839 | 0.7865 | 0.5451 | 0.6779 (0.6060–0.7483) | 0.9541 (0.9256–0.9805) | 0.9099 (0.8560–0.9570) | 0.9536 (0.9333–0.9708) | 390,181 | 1.50 | 15.29 | 19.73 | 19.69 |

### EfficientNet-B0 per-class test metrics

| Grade | Precision | Recall | F1 |
|---:|---:|---:|---:|
| 0 | 0.9832 | 0.9724 | 0.9778 |
| 1 | 0.4878 | 0.5405 | 0.5128 |
| 2 | 0.7717 | 0.7100 | 0.7396 |
| 3 | 0.2759 | 0.4211 | 0.3333 |
| 4 | 0.6923 | 0.6000 | 0.6429 |

Confusion matrix: [`results/efficientnet_test_confusion_matrix.png`](results/efficientnet_test_confusion_matrix.png).

### Baseline CNN per-class test metrics

| Grade | Precision | Recall | F1 |
|---:|---:|---:|---:|
| 0 | 0.9494 | 0.9337 | 0.9415 |
| 1 | 0.3333 | 0.7027 | 0.4522 |
| 2 | 0.8000 | 0.2800 | 0.4148 |
| 3 | 0.2642 | 0.7368 | 0.3889 |
| 4 | 0.6087 | 0.4667 | 0.5283 |

Confusion matrix: [`results/baseline_test_confusion_matrix.png`](results/baseline_test_confusion_matrix.png).

### Reproduce

From the project root in PowerShell (the existing `venv` uses CUDA-enabled PyTorch):

```powershell
.\venv\Scripts\Activate.ps1
python src\train_baseline.py
python src\evaluate.py
```

`src\evaluate.py` evaluates the existing `models\drscan_effnet_b0.pth` and the best-validation-QWK `models\baseline_cnn.pth`; it does not train or modify the EfficientNet checkpoint. Detailed results are in [`results/test_metrics.md`](results/test_metrics.md), [`results/test_metrics.json`](results/test_metrics.json), and [`results/comparison.csv`](results/comparison.csv).
