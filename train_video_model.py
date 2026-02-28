"""
VeritasAI — Video Deepfake Detection Model Training Script
============================================================
Extracts frames from AI-generated and real videos, trains a
MobileNetV2-based binary classifier, and exports to TFLite
for on-device Android inference.

Dataset:  ./vedio dataset/ai/   (fake videos)
          ./vedio dataset/real/ (real videos)
Output:   ./video_deepfake_detector.tflite
"""

import os
import sys
import numpy as np
import cv2
import tensorflow as tf
from tensorflow.keras import layers, Model
from tensorflow.keras.applications import MobileNetV2
from tensorflow.keras.callbacks import EarlyStopping, ReduceLROnPlateau
from pathlib import Path

# ─── Config ───────────────────────────────────────────────────────────
IMG_SIZE           = 224
FRAMES_PER_VIDEO   = 20      # Extract N evenly-spaced frames per video
BATCH_SIZE         = 32
EPOCHS_FROZEN      = 15      # Phase 1: train head only
EPOCHS_FINETUNE    = 15      # Phase 2: fine-tune top layers
LEARNING_RATE      = 1e-4
FINETUNE_LR        = 1e-5
TEST_VIDEO_COUNT   = 5       # Hold out N videos per class for testing
SEED               = 42

DATA_DIR   = Path("vedio dataset")
TFLITE_OUT = Path("video_deepfake_detector.tflite")

np.random.seed(SEED)
tf.random.set_seed(SEED)

# ─── Extract frames from videos ──────────────────────────────────────
print("🎬 Extracting frames from videos...")

fake_dir = DATA_DIR / "ai"
real_dir = DATA_DIR / "real"

if not fake_dir.exists() or not real_dir.exists():
    print(f"❌ Dataset not found. Expected:")
    print(f"   {fake_dir.resolve()}")
    print(f"   {real_dir.resolve()}")
    sys.exit(1)

def extract_frames(video_path, n_frames=FRAMES_PER_VIDEO):
    """Extract N evenly-spaced frames from a video."""
    frames = []
    cap = cv2.VideoCapture(str(video_path))
    if not cap.isOpened():
        print(f"   ⚠️ Could not open: {video_path.name}")
        return frames

    total_frames = int(cap.get(cv2.CAP_PROP_FRAME_COUNT))
    if total_frames <= 0:
        cap.release()
        return frames

    # Select evenly spaced frame indices
    indices = np.linspace(0, total_frames - 1, n_frames, dtype=int)

    for idx in indices:
        cap.set(cv2.CAP_PROP_POS_FRAMES, idx)
        ret, frame = cap.read()
        if ret:
            # Resize and convert BGR → RGB
            frame = cv2.resize(frame, (IMG_SIZE, IMG_SIZE))
            frame = cv2.cvtColor(frame, cv2.COLOR_BGR2RGB)
            frames.append(frame)

    cap.release()
    return frames

# Get video file lists
fake_videos = sorted(list(fake_dir.glob("*.mp4")))
real_videos = sorted(list(real_dir.glob("*.mp4")))

print(f"   Found {len(fake_videos)} fake + {len(real_videos)} real videos")

# Shuffle videos for train/test split
np.random.shuffle(fake_videos)
np.random.shuffle(real_videos)

# Split: hold out test videos
test_fake = fake_videos[:TEST_VIDEO_COUNT]
test_real = real_videos[:TEST_VIDEO_COUNT]
train_fake = fake_videos[TEST_VIDEO_COUNT:]
train_real = real_videos[TEST_VIDEO_COUNT:]

print(f"   Train videos: {len(train_fake)} fake + {len(train_real)} real")
print(f"   Test videos:  {len(test_fake)} fake + {len(test_real)} real")

# Extract frames
print("\n📸 Extracting training frames...")
train_frames = []
train_labels = []

for i, vpath in enumerate(train_fake):
    frames = extract_frames(vpath)
    train_frames.extend(frames)
    train_labels.extend([0] * len(frames))  # 0 = fake/AI
    print(f"   [{i+1}/{len(train_fake)}] fake: {vpath.name} → {len(frames)} frames")

for i, vpath in enumerate(train_real):
    frames = extract_frames(vpath)
    train_frames.extend(frames)
    train_labels.extend([1] * len(frames))  # 1 = real
    print(f"   [{i+1}/{len(train_real)}] real: {vpath.name} → {len(frames)} frames")

print(f"\n   Total training frames: {len(train_frames)}")

print("\n📸 Extracting test frames...")
test_frames = []
test_labels = []
test_video_boundaries = []  # Track which frames belong to which video

for vpath in test_fake:
    frames = extract_frames(vpath)
    test_video_boundaries.append((len(test_frames), len(test_frames) + len(frames), "fake", vpath.name))
    test_frames.extend(frames)
    test_labels.extend([0] * len(frames))

for vpath in test_real:
    frames = extract_frames(vpath)
    test_video_boundaries.append((len(test_frames), len(test_frames) + len(frames), "real", vpath.name))
    test_frames.extend(frames)
    test_labels.extend([1] * len(frames))

print(f"   Total test frames: {len(test_frames)}")

# Convert to numpy arrays
X_train = np.array(train_frames, dtype=np.float32)
y_train = np.array(train_labels, dtype=np.float32)
X_test = np.array(test_frames, dtype=np.float32)
y_test = np.array(test_labels, dtype=np.float32)

# Free memory
del train_frames, test_frames

# Split train into train + validation
val_size = int(len(X_train) * 0.15)
indices = np.random.permutation(len(X_train))
X_val = X_train[indices[:val_size]]
y_val = y_train[indices[:val_size]]
X_train = X_train[indices[val_size:]]
y_train = y_train[indices[val_size:]]

fake_count = int(np.sum(y_train == 0))
real_count = int(np.sum(y_train == 1))
print(f"\n📊 Dataset: {fake_count} fake + {real_count} real frames")
print(f"   Train: {len(X_train)} | Val: {len(X_val)} | Test: {len(X_test)}")

# ─── Data augmentation ───────────────────────────────────────────────
data_augmentation = tf.keras.Sequential([
    layers.RandomFlip("horizontal"),
    layers.RandomRotation(0.1),
    layers.RandomZoom(0.1),
    layers.RandomBrightness(0.1),
    layers.RandomContrast(0.1),
], name="data_augmentation")

preprocess = tf.keras.applications.mobilenet_v2.preprocess_input

# ─── Build model ─────────────────────────────────────────────────────
print("\n🏗️  Building MobileNetV2 model...")

base_model = MobileNetV2(
    input_shape=(IMG_SIZE, IMG_SIZE, 3),
    include_top=False,
    weights="imagenet",
)
base_model.trainable = False

inputs = layers.Input(shape=(IMG_SIZE, IMG_SIZE, 3))
x = data_augmentation(inputs)
x = preprocess(x)
x = base_model(x, training=False)
x = layers.GlobalAveragePooling2D()(x)
x = layers.Dropout(0.4)(x)
x = layers.Dense(128, activation="relu")(x)
x = layers.Dropout(0.3)(x)
outputs = layers.Dense(1, activation="sigmoid")(x)

model = Model(inputs, outputs)

# Handle class imbalance
weight_fake = len(y_train) / (2 * fake_count) if fake_count > 0 else 1.0
weight_real = len(y_train) / (2 * real_count) if real_count > 0 else 1.0
class_weights = {0: weight_fake, 1: weight_real}
print(f"   Class weights: fake={weight_fake:.2f}, real={weight_real:.2f}")

model.compile(
    optimizer=tf.keras.optimizers.Adam(LEARNING_RATE),
    loss="binary_crossentropy",
    metrics=["accuracy"],
)

total_params = model.count_params()
trainable = sum(tf.keras.backend.count_params(w) for w in model.trainable_weights)
print(f"   Total params: {total_params:,} | Trainable: {trainable:,}")

# ─── Phase 1: Train head ─────────────────────────────────────────────
print(f"\n🚀 Phase 1: Training classification head ({EPOCHS_FROZEN} epochs)...")

callbacks = [
    EarlyStopping(monitor="val_loss", patience=4, restore_best_weights=True, verbose=1),
    ReduceLROnPlateau(monitor="val_loss", factor=0.5, patience=2, verbose=1),
]

history1 = model.fit(
    X_train, y_train,
    validation_data=(X_val, y_val),
    epochs=EPOCHS_FROZEN,
    batch_size=BATCH_SIZE,
    class_weight=class_weights,
    callbacks=callbacks,
    verbose=1,
)

# ─── Phase 2: Fine-tune ──────────────────────────────────────────────
print(f"\n🔧 Phase 2: Fine-tuning top layers ({EPOCHS_FINETUNE} epochs)...")

base_model.trainable = True
fine_tune_at = len(base_model.layers) - 30
for layer in base_model.layers[:fine_tune_at]:
    layer.trainable = False

ft_trainable = sum(tf.keras.backend.count_params(w) for w in model.trainable_weights)
print(f"   Fine-tuning {len(base_model.layers) - fine_tune_at} layers ({ft_trainable:,} params)")

model.compile(
    optimizer=tf.keras.optimizers.Adam(FINETUNE_LR),
    loss="binary_crossentropy",
    metrics=["accuracy"],
)

history2 = model.fit(
    X_train, y_train,
    validation_data=(X_val, y_val),
    epochs=EPOCHS_FINETUNE,
    batch_size=BATCH_SIZE,
    class_weight=class_weights,
    callbacks=callbacks,
    verbose=1,
)

# ─── Evaluate: per-frame ─────────────────────────────────────────────
print("\n📈 Evaluating on held-out test set...")

test_loss, test_acc = model.evaluate(X_test, y_test, verbose=0)
print(f"   Frame-level Test Accuracy: {test_acc:.4f} ({test_acc*100:.1f}%)")

# Per-frame metrics
y_pred_probs = model.predict(X_test, verbose=0).flatten()
y_pred = (y_pred_probs > 0.5).astype(int)

tp = int(np.sum((y_test == 1) & (y_pred == 1)))
tn = int(np.sum((y_test == 0) & (y_pred == 0)))
fp = int(np.sum((y_test == 0) & (y_pred == 1)))
fn = int(np.sum((y_test == 1) & (y_pred == 0)))

precision = tp / (tp + fp) if (tp + fp) > 0 else 0
recall    = tp / (tp + fn) if (tp + fn) > 0 else 0
f1_score  = 2 * precision * recall / (precision + recall) if (precision + recall) > 0 else 0

print(f"\n   Frame Confusion Matrix:")
print(f"   ┌──────────────┬───────────┬───────────┐")
print(f"   │              │ Pred Fake │ Pred Real │")
print(f"   ├──────────────┼───────────┼───────────┤")
print(f"   │ Actual Fake  │ {tn:>7}   │ {fp:>7}   │")
print(f"   │ Actual Real  │ {fn:>7}   │ {tp:>7}   │")
print(f"   └──────────────┴───────────┴───────────┘")
print(f"   Precision: {precision:.4f} | Recall: {recall:.4f} | F1: {f1_score:.4f}")

# ─── Evaluate: per-video (majority vote) ─────────────────────────────
print(f"\n🎬 Per-video evaluation (frame averaging):")
correct_videos = 0
total_videos = len(test_video_boundaries)

for start, end, true_label, name in test_video_boundaries:
    if start >= end:
        continue
    frame_preds = y_pred_probs[start:end]
    avg_pred = float(np.mean(frame_preds))
    pred_label = "real" if avg_pred > 0.5 else "fake"
    is_correct = pred_label == true_label
    if is_correct:
        correct_videos += 1
    icon = "✅" if is_correct else "❌"
    print(f"   {icon} {name}: avg={avg_pred:.3f} → {pred_label} (actual: {true_label})")

video_acc = correct_videos / total_videos if total_videos > 0 else 0
print(f"\n   Video-level Accuracy: {correct_videos}/{total_videos} ({video_acc*100:.1f}%)")

# ─── Convert to TFLite ───────────────────────────────────────────────
print(f"\n📦 Converting to TFLite...")

converter = tf.lite.TFLiteConverter.from_keras_model(model)
converter.optimizations = [tf.lite.Optimize.DEFAULT]
converter.target_spec.supported_types = [tf.float16]

tflite_model = converter.convert()

with open(str(TFLITE_OUT), "wb") as f:
    f.write(tflite_model)

tflite_size_mb = os.path.getsize(str(TFLITE_OUT)) / (1024 * 1024)
print(f"   ✅ Saved: {TFLITE_OUT} ({tflite_size_mb:.1f} MB)")

# ─── Verify TFLite ───────────────────────────────────────────────────
print(f"\n🔍 Verifying TFLite model...")

interpreter = tf.lite.Interpreter(model_path=str(TFLITE_OUT))
interpreter.allocate_tensors()

input_details  = interpreter.get_input_details()
output_details = interpreter.get_output_details()

print(f"   Input:  {input_details[0]['shape']} {input_details[0]['dtype']}")
print(f"   Output: {output_details[0]['shape']} {output_details[0]['dtype']}")

# Quick test with a random frame
dummy = np.random.rand(1, IMG_SIZE, IMG_SIZE, 3).astype(np.float32)
interpreter.set_tensor(input_details[0]["index"], dummy)
interpreter.invoke()
out = interpreter.get_tensor(output_details[0]["index"])
print(f"   Dummy inference: {out[0][0]:.4f}")

print(f"\n{'='*50}")
print(f"✅ VIDEO MODEL TRAINING COMPLETE!")
print(f"   Model:          {TFLITE_OUT} ({tflite_size_mb:.1f} MB)")
print(f"   Frame accuracy: {test_acc*100:.1f}%")
print(f"   Video accuracy: {video_acc*100:.1f}%")
print(f"   Precision:      {precision*100:.1f}%")
print(f"   Recall:         {recall*100:.1f}%")
print(f"{'='*50}")
