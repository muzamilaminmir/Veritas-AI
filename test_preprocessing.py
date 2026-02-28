"""Test TFLite model preprocessing to find the correct input format."""
import tensorflow as tf
import numpy as np
import cv2
import os

interpreter = tf.lite.Interpreter(model_path='app/src/main/assets/deepfake_detector.tflite')
interpreter.allocate_tensors()
inp = interpreter.get_input_details()[0]
out = interpreter.get_output_details()[0]
print(f"Input: {inp['shape']} {inp['dtype']}")
print(f"Output: {out['shape']} {out['dtype']}")

fake_dir = 'image dataset/Fake'
real_dir = 'image dataset/Real'
fake_images = [f for f in os.listdir(fake_dir) if f.lower().endswith(('.jpg','.png','.jpeg'))][:5]
real_images = [f for f in os.listdir(real_dir) if f.lower().endswith(('.jpg','.png','.jpeg'))][:5]

def predict(img_path, preprocess_mode):
    img = cv2.imread(img_path)
    img = cv2.cvtColor(img, cv2.COLOR_BGR2RGB)
    img = cv2.resize(img, (224, 224)).astype(np.float32)
    if preprocess_mode == "raw":
        pass  # [0, 255]
    elif preprocess_mode == "normalized":
        img = img / 127.5 - 1.0  # [-1, 1]
    elif preprocess_mode == "scaled":
        img = img / 255.0  # [0, 1]
    img_input = np.expand_dims(img, 0)
    interpreter.set_tensor(inp['index'], img_input)
    interpreter.invoke()
    return interpreter.get_tensor(out['index'])[0][0]

for mode in ["raw", "normalized", "scaled"]:
    print(f"\n{'='*50}")
    print(f"Mode: {mode}")
    print(f"{'='*50}")
    
    correct = 0
    total = 0
    
    print("FAKE images:")
    for name in fake_images:
        pred = predict(os.path.join(fake_dir, name), mode)
        label = "FAKE" if pred < 0.5 else "REAL"
        ok = "OK" if pred < 0.5 else "WRONG"
        if pred < 0.5: correct += 1
        total += 1
        print(f"  {name}: {pred:.4f} -> {label} [{ok}]")
    
    print("REAL images:")
    for name in real_images:
        pred = predict(os.path.join(real_dir, name), mode)
        label = "FAKE" if pred < 0.5 else "REAL"
        ok = "OK" if pred >= 0.5 else "WRONG"
        if pred >= 0.5: correct += 1
        total += 1
        print(f"  {name}: {pred:.4f} -> {label} [{ok}]")
    
    print(f"\nAccuracy: {correct}/{total} ({100*correct/total:.0f}%)")
