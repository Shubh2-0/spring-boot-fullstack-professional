import os
import argparse
import sys
import random
from datetime import datetime
import requests

try:
    from dotenv import load_dotenv
    load_dotenv()
except ImportError:
    pass

# Retrieve keys
DEVTO_API_KEY = os.environ.get("DEVTO_API_KEY")
HASHNODE_TOKEN = os.environ.get("HASHNODE_TOKEN")
HASHNODE_PUBLICATION_ID = os.environ.get("HASHNODE_PUBLICATION_ID")
GEMINI_API_KEY = os.environ.get("GEMINI_API_KEY")

LOG_FILE = "published_blogs.txt"

TECH_TOPICS = [
    "Optimizing Spring Boot Connection Pooling with HikariCP",
    "Designing resilient caching layers using Redis degradation strategies",
    "Why defaults in Spring Transactional rollback might crash your database",
    "Monolith to Microservices: Implementing Change Data Capture with Debezium",
    "Mitigating connection leakages and memory exhaustion in WebClient",
    "Deep dive into Java HashMap internals and hash collisions",
    "Designing highly scalable rate limiters with Redis token buckets",
    "Understanding CAP theorem trade-offs in distributed system design",
    "Configuring custom circuit breakers with Resilience4j in Spring Boot",
    "Best practices for API design: GraphQL vs REST under load"
]

def log_action(message: str):
    timestamp = datetime.now().isoformat()
    log_line = f"[{timestamp}] {message}\n"
    print(log_line.strip())
    with open(LOG_FILE, "a", encoding="utf-8") as f:
        f.write(log_line)

def call_gemini(prompt: str) -> str:
    if not GEMINI_API_KEY:
        raise ValueError("GEMINI_API_KEY is not configured.")
    
    url = f"https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-latest:generateContent?key={GEMINI_API_KEY}"
    headers = {"Content-Type": "application/json"}
    payload = {
        "contents": [{
            "parts": [{"text": prompt}]
        }]
    }
    
    try:
        r = requests.post(url, headers=headers, json=payload, timeout=30)
        if r.status_code == 200:
            res = r.json()
            return res['candidates'][0]['content']['parts'][0]['text'].strip()
        else:
            raise Exception(f"Gemini API returned status {r.status_code}: {r.text}")
    except Exception as e:
        raise Exception(f"Gemini API request failed: {e}")

def generate_blog_post(topic: str) -> tuple[str, str, list[str]]:
    prompt = f"""
    You are an expert Backend Architect and Senior Technical Writer. Write a deep-dive, professional technical blog post about: '{topic}'.
    
    Structure rules:
    - Write a catchy, SEO-friendly title.
    - Write the article in markdown format with clear headers, detailed explanations, and high-quality syntax-highlighted code snippets (e.g. Java, Python, SQL, XML config).
    - Cover real production problems, root cause analysis, and explicit code solutions.
    - Keep it engaging and expert-level.
    - Recommend 3 to 4 short, relevant tags (e.g. java, springboot, systemdesign, webdev).
    
    Output format:
    The output MUST start with a line `TITLE: [Your Blog Title]` followed by a line `TAGS: [tag1, tag2, tag3]` followed by the markdown body starting with `---`.
    """
    
    response_text = call_gemini(prompt)
    
    # Parse title and tags
    lines = response_text.split("\n")
    title = f"Deep Dive: {topic}"
    tags = ["programming", "backend", "developer"]
    markdown_body = response_text
    
    try:
        for idx, line in enumerate(lines[:5]):
            if line.upper().startswith("TITLE:"):
                title = line.split(":", 1)[1].strip()
                # Clean quotes
                if title.startswith('"') and title.endswith('"'):
                    title = title[1:-1]
            elif line.upper().startswith("TAGS:"):
                tags_str = line.split(":", 1)[1].strip()
                # Clean brackets/quotes
                tags_str = tags_str.replace("[", "").replace("]", "").replace("'", "").replace('"', "")
                tags = [t.strip().lower() for t in tags_str.split(",") if t.strip()]
                
        # Extract markdown body after title/tags definitions
        body_start_idx = 0
        for idx, line in enumerate(lines[:5]):
            if line.startswith("---") or line.startswith("# "):
                body_start_idx = idx
                break
        if body_start_idx > 0:
            markdown_body = "\n".join(lines[body_start_idx:])
    except Exception as e:
        log_action(f"Warning parsing Gemini blog post structure: {e}")
        
    return title, markdown_body, tags

def post_to_devto(title: str, body: str, tags: list[str]) -> bool:
    if not DEVTO_API_KEY:
        log_action("Skip Dev.to: DEVTO_API_KEY is not configured.")
        return False
        
    url = "https://dev.to/api/articles"
    headers = {
        "api-key": DEVTO_API_KEY,
        "Content-Type": "application/json"
    }
    payload = {
        "article": {
            "title": title,
            "body_markdown": body,
            "published": True,
            "tags": tags[:4] # Dev.to limit is 4 tags
        }
    }
    
    try:
        r = requests.post(url, headers=headers, json=payload, timeout=20)
        if r.status_code == 201:
            article_url = r.json().get("url")
            log_action(f"SUCCESS: Blog post published on Dev.to! URL: {article_url}")
            return True
        else:
            log_action(f"ERROR: Dev.to API returned status {r.status_code}: {r.text}")
            return False
    except Exception as e:
        log_action(f"ERROR: Failed to post to Dev.to: {e}")
        return False

def post_to_hashnode(title: str, body: str, tags: list[str]) -> bool:
    if not HASHNODE_TOKEN or not HASHNODE_PUBLICATION_ID:
        log_action("Skip Hashnode: HASHNODE_TOKEN or HASHNODE_PUBLICATION_ID is not configured.")
        return False
        
    url = "https://gql.hashnode.com"
    headers = {
        "Authorization": f"Bearer {HASHNODE_TOKEN}" if not HASHNODE_TOKEN.startswith("Bearer ") else HASHNODE_TOKEN,
        "Content-Type": "application/json"
    }
    
    # GraphQL mutation
    query = """
    mutation PublishPost($input: PublishPostInput!) {
      publishPost(input: $input) {
        post {
          id
          url
        }
      }
    }
    """
    
    # Map simple tags to Hashnode tags structure
    # Hashnode tags query requires slug. We use alphanumeric slug
    hashnode_tags = []
    for tag in tags[:5]:
        slug = "".join([c for c in tag if c.isalnum()])
        hashnode_tags.append({"name": tag, "slug": slug})
        
    variables = {
        "input": {
            "publicationId": HASHNODE_PUBLICATION_ID,
            "title": title,
            "contentMarkdown": body,
            "tags": hashnode_tags,
            "disabledComments": False
        }
    }
    
    try:
        r = requests.post(url, headers=headers, json={"query": query, "variables": variables}, timeout=20)
        if r.status_code == 200:
            res = r.json()
            if "errors" in res:
                log_action(f"ERROR: Hashnode GraphQL returned errors: {res['errors']}")
                return False
            post_url = res.get("data", {}).get("publishPost", {}).get("post", {}).get("url")
            log_action(f"SUCCESS: Blog post published on Hashnode! URL: {post_url}")
            return True
        else:
            log_action(f"ERROR: Hashnode API returned status {r.status_code}: {r.text}")
            return False
    except Exception as e:
        log_action(f"ERROR: Failed to post to Hashnode: {e}")
        return False

def clean_markdown_body(body: str) -> str:
    """Strip any leading YAML front-matter block (between --- and ---) from the body."""
    body = body.strip()
    if body.startswith("---"):
        parts = body.split("---", 2)
        if len(parts) >= 3:
            return parts[2].strip()
    return body

def run_bot(dry_run: bool = False):
    log_action("Starting Blog Auto-Posting Bot...")
    topic = random.choice(TECH_TOPICS)
    log_action(f"Selected Topic: '{topic}'")
    
    try:
        title, body, tags = generate_blog_post(topic)
        body = clean_markdown_body(body)
        log_action(f"Generated Article Title: '{title}' ({len(body)} chars, tags: {tags})")
    except Exception as e:
        log_action(f"ERROR generating content: {e}")
        sys.exit(1)
        
    if dry_run:
        log_action("[DRY-RUN] Blog post generation successful. Skipping live publishing.")
        return
        
    devto_success = post_to_devto(title, body, tags)
    hashnode_success = post_to_hashnode(title, body, tags)
    
    if devto_success or hashnode_success:
        log_action("SUCCESS: Blog post successfully published to at least one platform!")
    else:
        log_action("WARNING: Blog post could not be published to any platform. Check configuration.")
        sys.exit(1)

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="Dev.to & Hashnode Auto Blog Publisher")
    parser.add_argument("--dry-run", action="store_true", help="Generate post without publishing")
    args = parser.parse_args()
    
    run_bot(dry_run=args.dry_run)
