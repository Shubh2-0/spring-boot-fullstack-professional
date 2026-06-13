"""
Reddit Technical Q&A Automation Bot
===================================
Finds recent questions about Java, Spring Boot, Databases, and System Design,
and uses Gemini API to generate helpful, technically detailed answers.

Usage:
    python reddit_bot.py              # run bot and post replies
    python reddit_bot.py --dry-run    # run bot in preview mode (no posting)
"""

import os
import sys
import argparse
from pathlib import Path
import praw
from google import genai
from dotenv import load_dotenv

# Load env variables from .env file
load_dotenv()

SCRIPT_DIR = Path(__file__).parent
HISTORY_FILE = SCRIPT_DIR / "interacted_submissions.txt"

# Target subreddits for backend developer engagement
SUBREDDITS = ["java", "springboot", "systemdesign", "learnprogramming", "webdev"]

# Keywords to ensure the post is relevant to our technical niche
RELEVANCE_KEYWORDS = {
    "java", "springboot", "spring boot", "jpa", "hibernate", "microservice",
    "system design", "rest api", "api", "database", "postgres", "sql", "mysql",
    "redis", "kafka", "multithreading", "concurrency", "docker", "kubernetes",
    "load balancer", "caching", "indexing"
}

def get_gemini_client():
    api_key = os.getenv("GEMINI_API_KEY")
    if not api_key:
        print("[ERROR] GEMINI_API_KEY not found in environment.")
        return None
    try:
        return genai.Client(api_key=api_key)
    except Exception as e:
        print(f"[ERROR] Failed to initialize Gemini Client: {e}")
        return None

def get_reddit_client():
    client_id = os.getenv("REDDIT_CLIENT_ID")
    client_secret = os.getenv("REDDIT_CLIENT_SECRET")
    username = os.getenv("REDDIT_USERNAME")
    password = os.getenv("REDDIT_PASSWORD")
    user_agent = os.getenv("REDDIT_USER_AGENT", "TechReplyBot/0.1 by u/unknown")

    # If any credentials are placeholder/empty, return mock client for testing
    if not all([client_id, client_secret, username, password]) or client_id == "your_reddit_client_id_here":
        print("[WARN] Reddit credentials missing or placeholders in .env. Running in MOCK mode.")
        return None

    try:
        return praw.Reddit(
            client_id=client_id,
            client_secret=client_secret,
            username=username,
            password=password,
            user_agent=user_agent
        )
    except Exception as e:
        print(f"[ERROR] Failed to connect to Reddit API: {e}")
        return None

def load_history():
    if not HISTORY_FILE.exists():
        return set()
    with open(HISTORY_FILE, "r") as f:
        return set(line.strip() for line in f if line.strip())

def save_history(submission_id):
    with open(HISTORY_FILE, "a") as f:
        f.write(f"{submission_id}\n")

def is_post_relevant(title, body):
    """Check if the post matches our core tech keywords."""
    combined = f"{title} {body}".lower()
    return any(keyword in combined for keyword in RELEVANCE_KEYWORDS)

def generate_answer(gemini_client, title, body):
    """Use Gemini 2.5 Flash to generate a detailed, formatting-rich answer."""
    prompt = f"""
You are an expert Backend Engineer and Software Architect. A developer is asking a technical question on Reddit.
Read the post details carefully and write a highly helpful, accurate, and detailed answer.

Post Title: {title}
Post Content:
\"\"\"
{body}
\"\"\"

Instructions:
1. Write a professional, encouraging, and highly technical response.
2. Structure your answer using markdown (use bolding, lists, and code blocks for code snippets if relevant).
3. Do NOT lecture or use corporate buzzwords (like "delve", "tapestry", "crucial", "vital").
4. Explain the *why* behind your suggestions. Provide practical backend engineering best practices.
5. Do NOT promote any specific brand, product, or link.
6. Keep the response concise but comprehensive (around 2-3 paragraphs, or structured bullet points).

Your Reddit Reply (directly formatted in markdown):
"""
    try:
        response = gemini_client.models.generate_content(
            model='gemini-flash-latest',
            contents=prompt
        )
        return response.text.strip()
    except Exception as e:
        print(f"[ERROR] Gemini generation failed: {e}")
        return None

def main():
    parser = argparse.ArgumentParser(description="Reddit Tech Q&A Automation Bot")
    parser.add_argument("--dry-run", action="store_true", help="Preview replies without posting to Reddit")
    parser.add_argument("--limit", type=int, default=10, help="Number of new posts to scan per subreddit")
    args = parser.parse_args()

    print("\n" + "=" * 50)
    print(f"  REDDIT AUTOMATION BOT {'(DRY RUN)' if args.dry_run else ''}")
    print("=" * 50)

    gemini_client = get_gemini_client()
    if not gemini_client:
        print("[ERROR] Cannot proceed without Gemini API Client.")
        sys.exit(1)

    reddit = get_reddit_client()
    history = load_history()
    print(f"[*] Loaded {len(history)} historically replied posts.")

    # Mock posts to showcase dry-run functionality if Reddit client is offline/mocked
    mock_posts = []
    if not reddit:
        print("[*] Loading sample posts for demonstration...")
        mock_posts = [
            {
                "id": "mock_post_1",
                "subreddit": "springboot",
                "title": "Why does my @Transactional rollback not work when calling method internally?",
                "selftext": "I have a service class with method A calling method B. Method B has @Transactional(rollbackFor = Exception.class) and throws an exception, but the transaction is not rolled back. What am I doing wrong?",
                "url": "https://reddit.com/r/springboot/mock1"
            },
            {
                "id": "mock_post_2",
                "subreddit": "systemdesign",
                "title": "How to prevent database connection exhaustion in microservices during high load?",
                "selftext": "Our Spring Boot microservice uses HikariCP and connects to PostgreSQL. During peak traffic, we run out of DB connections in the pool and requests start timing out. How should we scale or configure the pool?",
                "url": "https://reddit.com/r/systemdesign/mock2"
            }
        ]

    replies_count = 0

    if reddit:
        # Scan real subreddits
        for sub_name in SUBREDDITS:
            print(f"\n[*] Scanning r/{sub_name} (checking latest {args.limit} posts)...")
            try:
                subreddit = reddit.subreddit(sub_name)
                for submission in subreddit.new(limit=args.limit):
                    # Skip if already replied
                    if submission.id in history:
                        continue

                    # Skip non-relevant posts
                    if not is_post_relevant(submission.title, submission.selftext):
                        continue

                    print(f"\nFound relevant post in r/{sub_name}: '{submission.title}'")
                    print(f"URL: {submission.url}")

                    # Generate AI response
                    answer = generate_answer(gemini_client, submission.title, submission.selftext)
                    if not answer:
                        continue

                    print("\n--- Generated Answer ---")
                    print(answer)
                    print("------------------------")

                    if args.dry_run:
                        print("[DRY RUN] Skipping posting comment.")
                    else:
                        print("[ACTION] Posting reply comment...")
                        submission.reply(answer)
                        save_history(submission.id)
                        history.add(submission.id)
                        print("[SUCCESS] Replied successfully!")

                    replies_count += 1
                    # Small delay between posts to respect rate limits
                    import time
                    time.sleep(5)

            except Exception as e:
                print(f"[ERROR] Error scanning r/{sub_name}: {e}")
    else:
        # Execute mock runs
        for post in mock_posts:
            if post["id"] in history:
                continue

            print(f"\n[MOCK] Scanning r/{post['subreddit']}: '{post['title']}'")
            answer = generate_answer(gemini_client, post["title"], post["selftext"])
            if answer:
                print("\n--- Generated AI Answer ---")
                print(answer)
                print("---------------------------")
                
                if not args.dry_run:
                    save_history(post["id"])
                    history.add(post["id"])
                    print("[MOCK SUCCESS] Replied (simulated).")
                replies_count += 1

    print("\n" + "=" * 50)
    print(f"  Run Complete. Total Replied: {replies_count}")
    print("=" * 50 + "\n")

if __name__ == "__main__":
    main()
