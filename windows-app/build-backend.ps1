$ErrorActionPreference = 'Stop'
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$python = Join-Path $PSScriptRoot 'backend-build-venv\Scripts\python.exe'
$pyinstaller = Join-Path $PSScriptRoot 'backend-build-venv\Scripts\pyinstaller.exe'
$dist = Join-Path $PSScriptRoot 'backend-dist'
$work = Join-Path $PSScriptRoot 'backend-build'
$model = Join-Path $projectRoot 'android-app\app\src\main\assets\drscan.onnx'
$weights = Join-Path $projectRoot 'android-app\app\src\main\assets\classifier_weights.json'

if (-not (Test-Path $python)) {
    py -3.11 -m venv (Join-Path $PSScriptRoot 'backend-build-venv')
    if ($LASTEXITCODE -ne 0) { throw 'Could not create the isolated backend build environment.' }
}
& $python -m pip install --disable-pip-version-check --upgrade pip
if ($LASTEXITCODE -ne 0) { throw 'Could not update pip in the isolated backend build environment.' }
& $python -m pip install --disable-pip-version-check pyinstaller==6.22.3 onnxruntime==1.32.0 numpy==2.4.6 opencv-python-headless==5.1.0.95 fastapi==0.165.0 uvicorn==0.55.0 python-multipart==0.0.34
if ($LASTEXITCODE -ne 0) { throw 'Could not install standalone CPU inference dependencies.' }

& $pyinstaller --noconfirm --clean --onedir --noconsole --name drscan-backend `
    --distpath $dist --workpath $work --specpath $work --paths $projectRoot `
    --collect-binaries onnxruntime --collect-data onnxruntime --collect-all cv2 --collect-all fastapi --collect-all uvicorn --collect-all multipart `
    --add-data "$model;models" --add-data "$weights;models" `
    (Join-Path $projectRoot 'backend\standalone.py')
if ($LASTEXITCODE -ne 0) { throw 'PyInstaller failed to create the standalone CPU inference engine.' }
