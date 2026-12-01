import torch

print(f"PyTorch version: {torch.__version__}")
print(f"CUDA available: {torch.cuda.is_available()}")
if not torch.cuda.is_available():
    raise SystemExit("CUDA is not available. Check the NVIDIA driver and installed PyTorch build.")

print(f"GPU name: {torch.cuda.get_device_name(0)}")
x = torch.tensor([1.0, 2.0, 3.0], device="cuda")
y = x * 2
print(f"GPU tensor result: {y}")
print(f"Tensor device: {y.device}")
