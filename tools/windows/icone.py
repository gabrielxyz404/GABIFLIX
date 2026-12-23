"""windows/icon.ico a partir do ícone do FramePlay (o mesmo que o Mac usa)."""
import os
from PIL import Image
raiz = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..')
Image.open(os.path.join(raiz, 'images', 'icon_1024x1024.png')).convert('RGBA').save(
    os.path.join(raiz, 'windows', 'icon.ico'), sizes=[(s, s) for s in (16, 20, 24, 32, 40, 48, 64, 128, 256)])
