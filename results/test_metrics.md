# Test metrics and baseline comparison

Test images: 367. Bootstrap intervals use 1,000 percentile resamples.
CPU: 13th Gen Intel(R) Core(TM) i7-13650HX. GPU: NVIDIA GeForce RTX 4050 Laptop GPU.
ONNX Runtime CPU exports: EfficientNet-B0 `results/onnx_benchmark/efficientnet_b0.onnx` (15.2879 MB); Baseline CNN `results/onnx_benchmark/baseline_cnn.onnx` (1.4894 MB). The earlier CPU timings were measured with PyTorch eager inference.

## Overall and referable DR metrics

| Model | Accuracy | QWK | Macro F1 | Ref. sensitivity (95% CI) | Ref. specificity (95% CI) | Ref. precision (95% CI) | Ref. AUC (95% CI) | Parameters | .pth MB | ONNX MB | CPU avg ms | CPU median ms |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| EfficientNet-B0 | 0.7984 | 0.8996 | 0.6413 | 0.8859 (0.8321–0.9384) | 0.9312 (0.8957–0.9636) | 0.8980 (0.8496–0.9460) | 0.9795 (0.9677–0.9899) | 4013953 | 15.60 | 15.29 | 10.20 | 10.22 |
| Baseline CNN | 0.6839 | 0.7865 | 0.5451 | 0.6779 (0.6060–0.7483) | 0.9541 (0.9256–0.9805) | 0.9099 (0.8560–0.9570) | 0.9536 (0.9333–0.9708) | 390181 | 1.50 | 1.49 | 8.42 | 8.44 |

## EfficientNet-B0: per-class metrics

| Grade | Precision | Recall | F1 | Support |
|---:|---:|---:|---:|---:|
| 0 | 0.9832 | 0.9724 | 0.9778 | 181 |
| 1 | 0.4878 | 0.5405 | 0.5128 | 37 |
| 2 | 0.7717 | 0.7100 | 0.7396 | 100 |
| 3 | 0.2759 | 0.4211 | 0.3333 | 19 |
| 4 | 0.6923 | 0.6000 | 0.6429 | 30 |

Confusion matrix image: `results/efficientnet_test_confusion_matrix.png`.

## Baseline CNN: per-class metrics

| Grade | Precision | Recall | F1 | Support |
|---:|---:|---:|---:|---:|
| 0 | 0.9494 | 0.9337 | 0.9415 | 181 |
| 1 | 0.3333 | 0.7027 | 0.4522 | 37 |
| 2 | 0.8000 | 0.2800 | 0.4148 | 100 |
| 3 | 0.2642 | 0.7368 | 0.3889 | 19 |
| 4 | 0.6087 | 0.4667 | 0.5283 | 30 |

Confusion matrix image: `results/baseline_test_confusion_matrix.png`.
