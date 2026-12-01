# DRScan: diabetic retinopathy grading

This project trains an EfficientNet-B0 model to classify fundus photographs into diabetic retinopathy grades 0–4. It uses the Python virtual environment in `venv/` and the NVIDIA GPU through CUDA-enabled PyTorch.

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
└── results/
    ├── preprocessing_examples.png
    ├── training_log.csv
    └── training_curves.png
```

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
python -c "import pandas as pd; d=pd.read_csv('results/training_log.csv'); r=d.loc[d.val_qwk.idxmax()]; print(r[['epoch','val_qwk']])"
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
