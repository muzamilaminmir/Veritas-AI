import csv
import os

csv_path = "sms and message dataset/spam_parsed.csv"

# User's examples from prompt
examples = [
    # SAFE Missed Calls
    ("safe", "Missed call from +91 98765 43210 (Rohit Sharma)"),
    ("safe", "Missed call from +91 91234 56789 (Saved Contact: Aditya)"),
    ("safe", "Missed call from +91 88990 11223 (Unknown number, single call)"),
    ("safe", "Missed call from +91 99887 66554 (Friend / Family)"),
    
    # SPAM / SCAM Missed Calls
    ("scam", "Missed call from +91 93123 45678 (Truecaller: Telemarketing)"),
    ("scam", "Missed call from +91 78234 56789 (Unknown caller, repeated calls)"),
    ("scam", "Missed call from +91 90123 45678 (Spam reported number)"),
    ("scam", "Missed call from +375 447 894 221 (International unknown)"),
    ("scam", "Missed call from +882 132 456 789 (Premium international scam)"),
    ("scam", "Missed call from +91 87654 32109 (Reported scam number)"),
    ("scam", "Missed call from Private Number"),
    
    # SAFE Bank Messages
    ("safe", "Your A/C XXXX1234 is debited with INR 2,500.00 on 27-02-2026 at AMAZON. Available balance: INR 15,430.25. – SBI"),
    ("safe", "INR 10,000.00 has been credited to your A/C XXXX1234 on 27-02-2026 via IMPS. Available balance: INR 25,430.25. – HDFC Bank"),
    ("safe", "Your OTP for transaction of INR 4,999.00 is 482913. Do not share this OTP with anyone. – ICICI Bank"),
    ("safe", "INR 5,000 withdrawn from your A/C XXXX1234 at ATM on 27-02-2026. Available balance: INR 20,430.25. – Axis Bank"),
    ("safe", "Alert: Your account was logged in from a new device on 27-02-2026. If not you, contact customer care immediately. – SBI"),
    
    # FRAUD Bank Messages
    ("scam", "Dear customer, your bank account will be blocked today. Update your KYC immediately at http://secure-kyc-verify.com"),
    ("scam", "Congratulations! Your account has won ₹5,00,000. Click here to claim now: http://bank-reward-claim.com"),
    ("scam", "Your account verification OTP is 839201. Share this with customer support to avoid account suspension."),
    ("scam", "Urgent: Your account is suspended. Login here to reactivate: http://secure-bank-login.xyz"),
    ("scam", "Your debit card is blocked. Click here to activate: http://card-activate-secure.com"),
    
    # Suspicious Messages
    ("scam", "Your account has unusual activity. Verify now: http://verify-bank-secure.com"),
    ("scam", "Update your bank details immediately to avoid penalty."),
    ("scam", "Your ATM card will expire today. Update details now.")
]

# Read existing to prevent massive duplication if run multiple times
existing = set()
if os.path.exists(csv_path):
    with open(csv_path, "r", encoding="utf-8", errors="ignore") as f:
        reader = csv.DictReader(f)
        for row in reader:
            existing.add(row.get("text", "").strip())

new_count = 0
with open(csv_path, "a", encoding="utf-8", newline="") as f:
    writer = csv.writer(f)
    for label, text in examples:
        if text.strip() not in existing:
            writer.writerow([label, text])
            new_count += 1

print(f"Added {new_count} new custom examples to {csv_path}")
