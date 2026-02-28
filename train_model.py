"""
VeritasAI — Deepfake Detection Model Training Script
=====================================================
Trains a MobileNetV2-based binary classifier (Fake vs Real)
and exports to TensorFlow Lite for on-device Android inference.

Dataset expected at:  ./image dataset/Fake/  and  ./image dataset/Real/
Output:               ./deepfake_detector.tflite
"""

import os
import sys
import numpy as np
import tensorflow as tf
from tensorflow.keras import layers, Model
from tensorflow.keras.applications import MobileNetV2
from tensorflow.keras.callbacks import EarlyStopping, ReduceLROnPlateau
from pathlib import Path

# ─── Config ───────────────────────────────────────────────────────────
IMG_SIZE       = 224
BATCH_SIZE     = 32
EPOCHS_FROZEN  = 10      # Phase 1: train head only
EPOCHS_FINETUNE = 10     # Phase 2: fine-tune top layers
LEARNING_RATE  = 1e-4
FINETUNE_LR    = 1e-5
VALIDATION_SPLIT = 0.15
TEST_SPLIT     = 0.15   # held out from training entirely
SEED           = 42

DATA_DIR   = Path("image dataset")
OUTPUT_DIR = Path(".")
TFLITE_OUT = OUTPUT_DIR / "deepfake_detector.tflite"

# ─── Verify dataset ──────────────────────────────────────────────────
fake_dir = DATA_DIR / "Fake"
real_dir = DATA_DIR / "Real"

if not fake_dir.exists() or not real_dir.exists():
    print(f"❌ Dataset not found. Expected directories:")
    print(f"   {fake_dir.resolve()}")
    print(f"   {real_dir.resolve()}")
    sys.exit(1)

fake_count = len(list(fake_dir.glob("*.jpg"))) + len(list(fake_dir.glob("*.png")))
real_count = len(list(real_dir.glob("*.jpg"))) + len(list(real_dir.glob("*.png")))
total = fake_count + real_count
print(f"📊 Dataset: {fake_count} fake + {real_count} real = {total} images")

# ─── Build datasets with train/val/test split ────────────────────────
print("\n🔄 Loading and splitting dataset...")

# Load full training+validation set (test split will be carved out)
full_ds = tf.keras.utils.image_dataset_from_directory(
    str(DATA_DIR),
    image_size=(IMG_SIZE, IMG_SIZE),
    batch_size=BATCH_SIZE,
    label_mode="binary",
    shuffle=True,
    seed=SEED,
)

class_names = full_ds.class_names
print(f"   Classes: {class_names}")  # Should be ['Fake', 'Real']

# Calculate split sizes (in batches)
total_batches = tf.data.experimental.cardinality(full_ds).numpy()
test_batches  = max(1, int(total_batches * TEST_SPLIT))
val_batches   = max(1, int(total_batches * VALIDATION_SPLIT))
train_batches = total_batches - test_batches - val_batches

print(f"   Split: {train_batches} train / {val_batches} val / {test_batches} test batches")

test_ds  = full_ds.take(test_batches)
remaining = full_ds.skip(test_batches)
val_ds   = remaining.take(val_batches)
train_ds = remaining.skip(val_batches)

# ─── Data augmentation ───────────────────────────────────────────────
data_augmentation = tf.keras.Sequential([
    layers.RandomFlip("horizontal"),
    layers.RandomRotation(0.15),
    layers.RandomZoom(0.1),
    layers.RandomBrightness(0.1),
    layers.RandomContrast(0.1),
], name="data_augmentation")

# Preprocessing: MobileNetV2 expects [-1, 1] range
preprocess = tf.keras.applications.mobilenet_v2.preprocess_input

# Performance optimization
AUTOTUNE = tf.data.AUTOTUNE
train_ds = train_ds.prefetch(AUTOTUNE)
val_ds   = val_ds.prefetch(AUTOTUNE)
test_ds  = test_ds.prefetch(AUTOTUNE)

# ─── Build model ─────────────────────────────────────────────────────
print("\n🏗️  Building MobileNetV2 model...")

base_model = MobileNetV2(
    input_shape=(IMG_SIZE, IMG_SIZE, 3),
    include_top=False,
    weights="imagenet",
)
base_model.trainable = False  # Freeze for Phase 1

# Classification head
inputs = layers.Input(shape=(IMG_SIZE, IMG_SIZE, 3))
x = data_augmentation(inputs)
x = preprocess(x)
x = base_model(x, training=False)
x = layers.GlobalAveragePooling2D()(x)
x = layers.Dropout(0.3)(x)
x = layers.Dense(128, activation="relu")(x)
x = layers.Dropout(0.2)(x)
outputs = layers.Dense(1, activation="sigmoid")(x)

model = Model(inputs, outputs)

model.compile(
    optimizer=tf.keras.optimizers.Adam(LEARNING_RATE),
    loss="binary_crossentropy",
    metrics=["accuracy"],
)

total_params = model.count_params()
trainable_params = sum(tf.keras.backend.count_params(w) for w in model.trainable_weights)
print(f"   Total params: {total_params:,}")
print(f"   Trainable params: {trainable_params:,}")

# ─── Phase 1: Train classification head ──────────────────────────────
print(f"\n🚀 Phase 1: Training classification head ({EPOCHS_FROZEN} epochs)...")

callbacks = [
    EarlyStopping(monitor="val_loss", patience=3, restore_best_weights=True, verbose=1),
    ReduceLROnPlateau(monitor="val_loss", factor=0.5, patience=2, verbose=1),
]

history1 = model.fit(
    train_ds,
    validation_data=val_ds,
    epochs=EPOCHS_FROZEN,
    callbacks=callbacks,
    verbose=1,
)

# ─── Phase 2: Fine-tune top layers ───────────────────────────────────
print(f"\n🔧 Phase 2: Fine-tuning top layers ({EPOCHS_FINETUNE} epochs)...")

# Unfreeze the top ~30 layers of MobileNetV2
base_model.trainable = True
fine_tune_at = len(base_model.layers) - 30

for layer in base_model.layers[:fine_tune_at]:
    layer.trainable = False

trainable_params_ft = sum(tf.keras.backend.count_params(w) for w in model.trainable_weights)
print(f"   Fine-tuning {len(base_model.layers) - fine_tune_at} layers")
print(f"   Trainable params: {trainable_params_ft:,}")

model.compile(
    optimizer=tf.keras.optimizers.Adam(FINETUNE_LR),
    loss="binary_crossentropy",
    metrics=["accuracy"],
)

history2 = model.fit(
    train_ds,
    validation_data=val_ds,
    epochs=EPOCHS_FINETUNE,
    callbacks=callbacks,
    verbose=1,
)

# ─── Evaluate on test set ────────────────────────────────────────────
print("\n📈 Evaluating on held-out test set...")

test_loss, test_acc = model.evaluate(test_ds, verbose=0)
print(f"   Test Loss:     {test_loss:.4f}")
print(f"   Test Accuracy: {test_acc:.4f} ({test_acc*100:.1f}%)")

# Per-class metrics
y_true = []
y_pred = []
for images, labels in test_ds:
    preds = model.predict(images, verbose=0)
    y_true.extend(labels.numpy().flatten())
    y_pred.extend((preds.flatten() > 0.5).astype(int))

y_true = np.array(y_true)
y_pred = np.array(y_pred)

# Confusion matrix
tp = np.sum((y_true == 1) & (y_pred == 1))
tn = np.sum((y_true == 0) & (y_pred == 0))
fp = np.sum((y_true == 0) & (y_pred == 1))
fn = np.sum((y_true == 1) & (y_pred == 0))

precision = tp / (tp + fp) if (tp + fp) > 0 else 0
recall    = tp / (tp + fn) if (tp + fn) > 0 else 0
f1        = 2 * precision * recall / (precision + recall) if (precision + recall) > 0 else 0

print(f"\n   Confusion Matrix:")
print(f"   ┌──────────────┬───────────┬───────────┐")
print(f"   │              │ Pred Fake │ Pred Real │")
print(f"   ├──────────────┼───────────┼───────────┤")
print(f"   │ Actual Fake  │ {tn:>7}   │ {fp:>7}   │")
print(f"   │ Actual Real  │ {fn:>7}   │ {tp:>7}   │")
print(f"   └──────────────┴───────────┴───────────┘")
print(f"\n   Precision: {precision:.4f}")
print(f"   Recall:    {recall:.4f}")
print(f"   F1 Score:  {f1:.4f}")

# ─── Convert to TFLite ───────────────────────────────────────────────
print(f"\n📦 Converting to TFLite...")

converter = tf.lite.TFLiteConverter.from_keras_model(model)
converter.optimizations = [tf.lite.Optimize.DEFAULT]

# Use float16 quantization for good balance of size vs accuracy
converter.target_spec.supported_types = [tf.float16]

tflite_model = converter.convert()

with open(str(TFLITE_OUT), "wb") as f:
    f.write(tflite_model)

tflite_size_mb = os.path.getsize(str(TFLITE_OUT)) / (1024 * 1024)
print(f"   ✅ Saved: {TFLITE_OUT} ({tflite_size_mb:.1f} MB)")

# ─── Verify TFLite model ─────────────────────────────────────────────
print(f"\n🔍 Verifying TFLite model...")

interpreter = tf.lite.Interpreter(model_path=str(TFLITE_OUT))
interpreter.allocate_tensors()

input_details  = interpreter.get_input_details()
output_details = interpreter.get_output_details()

print(f"   Input:  {input_details[0]['shape']} {input_details[0]['dtype']}")
print(f"   Output: {output_details[0]['shape']} {output_details[0]['dtype']}")

# Quick inference test with a dummy image
test_input = np.random.rand(1, IMG_SIZE, IMG_SIZE, 3).astype(np.float32)
interpreter.set_tensor(input_details[0]["index"], test_input)
interpreter.invoke()
test_output = interpreter.get_tensor(output_details[0]["index"])
print(f"   Test inference output: {test_output[0][0]:.4f} (dummy input)")

print(f"\n{'='*50}")
print(f"✅ TRAINING COMPLETE!")
print(f"   Model:    {TFLITE_OUT}")
print(f"   Size:     {tflite_size_mb:.1f} MB")
print(f"   Accuracy: {test_acc*100:.1f}%")
print(f"{'='*50}")
