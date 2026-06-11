# Reddit Technical Q&A Automation Bot

This bot scans developer subreddits for relevant questions about Java, Spring Boot, Databases, and System Design, generates highly technical, formatted answers using the **Gemini 2.5 Flash API**, and replies automatically.

---

## Technical Stack
- **Python**: Version 3.10+
- **PRAW**: Python Reddit API Wrapper
- **Gemini SDK**: `google-genai`

---

## Setup & Running Instructions

### 1. Prerequisites
Install dependencies:
```bash
pip install -r requirements.txt
```

### 2. Configure Credentials (`.env`)
Fill in your credentials in `.env` (refer to `.env.example`):
```env
REDDIT_CLIENT_ID=your_reddit_client_id
REDDIT_CLIENT_SECRET=your_reddit_client_secret
REDDIT_USERNAME=your_reddit_username
REDDIT_PASSWORD=your_reddit_password
REDDIT_USER_AGENT=TechReplyBot/0.1 by u/your_reddit_username

GEMINI_API_KEY=your_gemini_api_key
```

### 3. Run Locally (Dry Run Mode)
Test the bot by generating responses for sample questions without posting to Reddit:
```bash
python reddit_bot.py --dry-run
```

### 4. Run Live
Run the bot to post actual comments on Reddit:
```bash
python reddit_bot.py
```

---

## GitHub Actions Deploy

To run this bot automatically on GitHub:
1. Create a new GitHub repository.
2. Push this directory to the repository.
3. Go to **Settings → Secrets and Variables → Actions**.
4. Add the following repository secrets:
   - `REDDIT_CLIENT_ID`
   - `REDDIT_CLIENT_SECRET`
   - `REDDIT_USERNAME`
   - `REDDIT_PASSWORD`
   - `REDDIT_USER_AGENT`
   - `GEMINI_API_KEY`
5. The bot will automatically run every 6 hours and push back updated `interacted_submissions.txt` logs.
