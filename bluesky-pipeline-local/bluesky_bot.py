import os
import argparse
import sys
from datetime import datetime
import requests

try:
    from dotenv import load_dotenv
    load_dotenv()
except ImportError:
    pass

# Retrieve keys
BLUESKY_USERNAME = os.environ.get("BLUESKY_USERNAME")
BLUESKY_PASSWORD = os.environ.get("BLUESKY_PASSWORD")
GEMINI_API_KEY = os.environ.get("GEMINI_API_KEY")

LOG_FILE = "interacted_bluesky.txt"

def log_action(message: str):
    timestamp = datetime.now().isoformat()
    log_line = f"[{timestamp}] {message}\n"
    print(log_line.strip())
    with open(LOG_FILE, "a", encoding="utf-8") as f:
        f.write(log_line)

def call_gemini(prompt: str) -> str:
    if not GEMINI_API_KEY:
        raise ValueError("GEMINI_API_KEY is not configured.")
    
    url = f"https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key={GEMINI_API_KEY}"
    headers = {"Content-Type": "application/json"}
    payload = {
        "contents": [{
            "parts": [{"text": prompt}]
        }]
    }
    
    try:
        r = requests.post(url, headers=headers, json=payload, timeout=20)
        if r.status_code == 200:
            res = r.json()
            return res['candidates'][0]['content']['parts'][0]['text'].strip()
        else:
            raise Exception(f"Gemini API returned status {r.status_code}: {r.text}")
    except Exception as e:
        raise Exception(f"Gemini API request failed: {e}")

def generate_bluesky_post() -> str:
    prompt = """
    You are an expert Backend Engineer and Tech Influencer. Write a short, highly engaging, and expert-level technical tip or system design insight for developers on Bluesky.
    
    Topic focus: Databases, Java, Spring Boot, microservices patterns, caching strategies, or system scaling.
    
    Format rules:
    - Keep it under 280 characters (Bluesky's limit).
    - Write in a natural, conversational, and direct tone. No generic corporate intro.
    - Do not use hashtags or emojis.
    - Ensure it is a complete, valuable thought that fits fully within the character limit.
    """
    
    post_text = call_gemini(prompt)
    
    # Strip quotes if generated
    if post_text.startswith('"') and post_text.endswith('"'):
        post_text = post_text[1:-1]
    
    # Ensure character limit compliance
    if len(post_text) > 280:
        post_text = post_text[:277] + "..."
        
    return post_text

def run_bot(dry_run: bool = False):
    log_action("Starting Bluesky Automation Bot...")
    
    try:
        post_text = generate_bluesky_post()
        log_action(f"Generated Tech Post ({len(post_text)} chars): '{post_text}'")
    except Exception as e:
        log_action(f"ERROR generating content: {e}")
        sys.exit(1)
        
    if dry_run:
        log_action("[DRY-RUN] Post generation successful. Skipping live Bluesky publish.")
        return
        
    if not BLUESKY_USERNAME or not BLUESKY_PASSWORD:
        log_action("ERROR: BLUESKY_USERNAME or BLUESKY_PASSWORD is not set in environment.")
        sys.exit(1)
        
    try:
        from atproto import Client
        client = Client()
        log_action(f"Authenticating with Bluesky as {BLUESKY_USERNAME}...")
        client.login(BLUESKY_USERNAME, BLUESKY_PASSWORD)
        
        log_action("Publishing post to Bluesky...")
        client.send_post(text=post_text)
        log_action("SUCCESS: Post published successfully on Bluesky!")
    except Exception as e:
        log_action(f"ERROR during Bluesky posting: {e}")
        sys.exit(1)

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="Bluesky Tech-Tip Auto Publisher")
    parser.add_argument("--dry-run", action="store_true", help="Generate post without publishing")
    args = parser.parse_args()
    
    run_bot(dry_run=args.dry_run)
