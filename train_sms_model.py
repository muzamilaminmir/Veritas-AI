"""
VeritasAI — SMS/Text Spam Detection Model Training Script
==========================================================
Trains a TF-IDF + Dense NN classifier (Safe vs Scam/Spam)
and exports to TensorFlow Lite for on-device Android inference.

Dataset:  ./sms and message dataset/spam_parsed.csv
Output:   ./sms_spam_detector.tflite  +  ./tfidf_vocab.json
"""

import os
import sys
import json
import re
import numpy as np
import tensorflow as tf
from tensorflow.keras import layers, Model
from tensorflow.keras.callbacks import EarlyStopping, ReduceLROnPlateau
from pathlib import Path

# ─── Config ───────────────────────────────────────────────────────────
MAX_FEATURES    = 5000       # TF-IDF vocabulary size
BATCH_SIZE      = 64
EPOCHS          = 30
LEARNING_RATE   = 1e-3
SEED            = 42
TEST_SPLIT      = 0.15
VAL_SPLIT       = 0.15

DATA_DIR    = Path("sms and message dataset")
TFLITE_OUT  = Path("sms_spam_detector.tflite")
VOCAB_OUT   = Path("tfidf_vocab.json")

np.random.seed(SEED)
tf.random.set_seed(SEED)

# ─── Load datasets ───────────────────────────────────────────────────
print("📊 Loading datasets...")

import csv

texts = []
labels = []

# 1. Load spam_parsed.csv (label, text) — primary SMS dataset
csv_path = DATA_DIR / "spam_parsed.csv"
with open(csv_path, "r", encoding="utf-8", errors="ignore") as f:
    reader = csv.DictReader(f)
    for row in reader:
        label = row.get("label", "").strip().lower()
        text = row.get("text", "").strip()
        if text and label in ("safe", "scam"):
            texts.append(text)
            labels.append(0 if label == "safe" else 1)  # 0=safe, 1=scam

print(f"   spam_parsed.csv: {len(texts)} messages")

# 2. Also load emails.csv if it has useful text data
emails_path = DATA_DIR / "emails.csv"
email_count = 0
try:
    with open(emails_path, "r", encoding="utf-8", errors="ignore") as f:
        reader = csv.reader(f)
        header = next(reader)
        # Check if it has text and label columns
        # emails.csv appears to be word-frequency format, check first col
        if len(header) > 2 and header[0].lower() in ("email", "text", ""):
            # Word-frequency format — not directly usable as text
            print(f"   emails.csv: word-frequency format (skipping — not raw text)")
        else:
            print(f"   emails.csv: {len(header)} columns, checking format...")
except Exception as e:
    print(f"   emails.csv: error reading ({e})")

total = len(texts)
spam_count = sum(labels)
safe_count = total - spam_count
print(f"\n📊 Final dataset: {safe_count} safe + {spam_count} scam = {total} messages")
print(f"   Class ratio: {safe_count/total:.1%} safe / {spam_count/total:.1%} scam")

# ─── Text preprocessing ──────────────────────────────────────────────
print("\n🔄 Preprocessing text...")

def clean_text(text):
    """Clean text for TF-IDF vectorization."""
    text = text.lower()
    text = re.sub(r'http\S+|www\.\S+', ' URL ', text)       # URLs
    text = re.sub(r'\b\d{5,}\b', ' NUMBER ', text)           # Long numbers
    text = re.sub(r'[£$₹]\d+', ' MONEY ', text)              # Money
    text = re.sub(r'\b\d{10,}\b', ' PHONE ', text)            # Phone numbers
    text = re.sub(r'[^\w\s]', ' ', text)                      # Punctuation
    text = re.sub(r'\s+', ' ', text).strip()                  # Extra spaces
    return text

cleaned_texts = [clean_text(t) for t in texts]

# ─── TF-IDF Vectorization ────────────────────────────────────────────
print("📝 Building TF-IDF vocabulary...")

from collections import Counter
import math

# Tokenize
tokenized = [t.split() for t in cleaned_texts]

# Document frequency
doc_freq = Counter()
for tokens in tokenized:
    for token in set(tokens):
        doc_freq[token] += 1

# Select top features by document frequency
vocab = [word for word, _ in doc_freq.most_common(MAX_FEATURES)]
word_to_idx = {word: idx for idx, word in enumerate(vocab)}

print(f"   Vocabulary size: {len(vocab)}")

# Compute TF-IDF matrix
n_docs = len(tokenized)
tfidf_matrix = np.zeros((n_docs, len(vocab)), dtype=np.float32)

for i, tokens in enumerate(tokenized):
    tf_counter = Counter(tokens)
    doc_len = len(tokens) if tokens else 1
    for token, count in tf_counter.items():
        if token in word_to_idx:
            idx = word_to_idx[token]
            tf_score = count / doc_len
            idf_score = math.log((n_docs + 1) / (doc_freq[token] + 1)) + 1
            tfidf_matrix[i, idx] = tf_score * idf_score

# Normalize rows
row_norms = np.linalg.norm(tfidf_matrix, axis=1, keepdims=True)
row_norms[row_norms == 0] = 1
tfidf_matrix = tfidf_matrix / row_norms

labels_array = np.array(labels, dtype=np.float32)

print(f"   TF-IDF matrix shape: {tfidf_matrix.shape}")

# ─── Train/Val/Test split ────────────────────────────────────────────
print("\n🔀 Splitting dataset...")

indices = np.random.permutation(n_docs)
test_size = int(n_docs * TEST_SPLIT)
val_size = int(n_docs * VAL_SPLIT)
train_size = n_docs - test_size - val_size

test_idx = indices[:test_size]
val_idx = indices[test_size:test_size + val_size]
train_idx = indices[test_size + val_size:]

X_train, y_train = tfidf_matrix[train_idx], labels_array[train_idx]
X_val, y_val = tfidf_matrix[val_idx], labels_array[val_idx]
X_test, y_test = tfidf_matrix[test_idx], labels_array[test_idx]

print(f"   Train: {len(X_train)} | Val: {len(X_val)} | Test: {len(X_test)}")

# ─── Build model ─────────────────────────────────────────────────────
print("\n🏗️  Building Dense NN model...")

inputs = layers.Input(shape=(len(vocab),))
x = layers.Dense(256, activation="relu")(inputs)
x = layers.BatchNormalization()(x)
x = layers.Dropout(0.3)(x)
x = layers.Dense(128, activation="relu")(x)
x = layers.BatchNormalization()(x)
x = layers.Dropout(0.2)(x)
x = layers.Dense(64, activation="relu")(x)
x = layers.Dropout(0.15)(x)
outputs = layers.Dense(1, activation="sigmoid")(x)

model = Model(inputs, outputs)

# Handle class imbalance with class weights
n_safe = int(np.sum(y_train == 0))
n_scam = int(np.sum(y_train == 1))
weight_safe = n_docs / (2 * n_safe) if n_safe > 0 else 1.0
weight_scam = n_docs / (2 * n_scam) if n_scam > 0 else 1.0
class_weights = {0: weight_safe, 1: weight_scam}
print(f"   Class weights: safe={weight_safe:.2f}, scam={weight_scam:.2f}")

model.compile(
    optimizer=tf.keras.optimizers.Adam(LEARNING_RATE),
    loss="binary_crossentropy",
    metrics=["accuracy"],
)

model.summary()

# ─── Train ────────────────────────────────────────────────────────────
print(f"\n🚀 Training ({EPOCHS} epochs max, early stopping)...")

callbacks = [
    EarlyStopping(monitor="val_loss", patience=5, restore_best_weights=True, verbose=1),
    ReduceLROnPlateau(monitor="val_loss", factor=0.5, patience=3, verbose=1),
]

history = model.fit(
    X_train, y_train,
    validation_data=(X_val, y_val),
    epochs=EPOCHS,
    batch_size=BATCH_SIZE,
    class_weight=class_weights,
    callbacks=callbacks,
    verbose=1,
)

# ─── Evaluate on test set ────────────────────────────────────────────
print("\n📈 Evaluating on held-out test set...")

test_loss, test_acc = model.evaluate(X_test, y_test, verbose=0)
print(f"   Test Loss:     {test_loss:.4f}")
print(f"   Test Accuracy: {test_acc:.4f} ({test_acc*100:.1f}%)")

# Per-class metrics
y_pred = (model.predict(X_test, verbose=0).flatten() > 0.5).astype(int)

tp = int(np.sum((y_test == 1) & (y_pred == 1)))
tn = int(np.sum((y_test == 0) & (y_pred == 0)))
fp = int(np.sum((y_test == 0) & (y_pred == 1)))
fn = int(np.sum((y_test == 1) & (y_pred == 0)))

precision = tp / (tp + fp) if (tp + fp) > 0 else 0
recall    = tp / (tp + fn) if (tp + fn) > 0 else 0
f1        = 2 * precision * recall / (precision + recall) if (precision + recall) > 0 else 0

print(f"\n   Confusion Matrix:")
print(f"   ┌──────────────┬───────────┬───────────┐")
print(f"   │              │ Pred Safe │ Pred Scam │")
print(f"   ├──────────────┼───────────┼───────────┤")
print(f"   │ Actual Safe  │ {tn:>7}   │ {fp:>7}   │")
print(f"   │ Actual Scam  │ {fn:>7}   │ {tp:>7}   │")
print(f"   └──────────────┴───────────┴───────────┘")
print(f"\n   Precision: {precision:.4f}")
print(f"   Recall:    {recall:.4f}")
print(f"   F1 Score:  {f1:.4f}")

# ─── Export TF-IDF vocabulary ─────────────────────────────────────────
print(f"\n📦 Exporting vocabulary...")

vocab_data = {
    "vocab": vocab,
    "word_to_idx": word_to_idx,
    "max_features": MAX_FEATURES,
    "n_docs_trained": n_docs,
    "doc_freq": {w: doc_freq[w] for w in vocab},
}

with open(str(VOCAB_OUT), "w", encoding="utf-8") as f:
    json.dump(vocab_data, f, ensure_ascii=False)

vocab_size_kb = os.path.getsize(str(VOCAB_OUT)) / 1024
print(f"   ✅ Saved: {VOCAB_OUT} ({vocab_size_kb:.0f} KB)")

# ─── Convert to TFLite ───────────────────────────────────────────────
print(f"\n📦 Converting to TFLite...")

converter = tf.lite.TFLiteConverter.from_keras_model(model)
converter.optimizations = [tf.lite.Optimize.DEFAULT]
converter.target_spec.supported_types = [tf.float16]

tflite_model = converter.convert()

with open(str(TFLITE_OUT), "wb") as f:
    f.write(tflite_model)

tflite_size_kb = os.path.getsize(str(TFLITE_OUT)) / 1024
print(f"   ✅ Saved: {TFLITE_OUT} ({tflite_size_kb:.0f} KB)")

# ─── Verify TFLite model ─────────────────────────────────────────────
print(f"\n🔍 Verifying TFLite model...")

interpreter = tf.lite.Interpreter(model_path=str(TFLITE_OUT))
interpreter.allocate_tensors()

input_details  = interpreter.get_input_details()
output_details = interpreter.get_output_details()

print(f"   Input:  {input_details[0]['shape']} {input_details[0]['dtype']}")
print(f"   Output: {output_details[0]['shape']} {output_details[0]['dtype']}")

# Test with a known scam message
test_scam = "WINNER!! You have been selected to receive a £1000 prize. Call 09061701461 NOW!"
test_safe = "Hey, I'll be home in 20 minutes. Want me to pick up dinner?"

def predict_text(text, interpreter, vocab, word_to_idx, doc_freq, n_docs):
    cleaned = clean_text(text)
    tokens = cleaned.split()
    vec = np.zeros((1, len(vocab)), dtype=np.float32)
    tf_counter = Counter(tokens)
    doc_len = len(tokens) if tokens else 1
    for token, count in tf_counter.items():
        if token in word_to_idx:
            idx = word_to_idx[token]
            tf_val = count / doc_len
            idf_val = math.log((n_docs + 1) / (doc_freq.get(token, 0) + 1)) + 1
            vec[0, idx] = tf_val * idf_val
    norm = np.linalg.norm(vec)
    if norm > 0:
        vec = vec / norm
    interpreter.set_tensor(input_details[0]["index"], vec)
    interpreter.invoke()
    return interpreter.get_tensor(output_details[0]["index"])[0][0]

scam_score = predict_text(test_scam, interpreter, vocab, word_to_idx, doc_freq, n_docs)
safe_score = predict_text(test_safe, interpreter, vocab, word_to_idx, doc_freq, n_docs)

print(f"\n   Test predictions:")
print(f"   📨 Scam: \"{test_scam[:60]}...\" → {scam_score:.4f} ({'SCAM ✓' if scam_score > 0.5 else 'MISS ✗'})")
print(f"   📨 Safe: \"{test_safe[:60]}\" → {safe_score:.4f} ({'SAFE ✓' if safe_score < 0.5 else 'MISS ✗'})")

print(f"\n{'='*50}")
print(f"✅ TRAINING COMPLETE!")
print(f"   Model:      {TFLITE_OUT} ({tflite_size_kb:.0f} KB)")
print(f"   Vocabulary:  {VOCAB_OUT} ({vocab_size_kb:.0f} KB)")
print(f"   Accuracy:    {test_acc*100:.1f}%")
print(f"   Precision:   {precision*100:.1f}%")
print(f"   Recall:      {recall*100:.1f}%")
print(f"{'='*50}")
