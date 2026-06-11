import time
import random
import os
import json
import re
import requests
from datetime import datetime, timedelta

try:
    from dotenv import load_dotenv
    load_dotenv()
except ImportError:
    pass

TOKEN = os.environ["GH_TOKEN"]
MAX_FOLLOW = int(os.environ.get("MAX_FOLLOW", 30))  # Max users to follow per run
DATA_FILE = "followed_users.json"

# Target popular Indian developers/influencers with huge followings of active Indian developers
TARGET_USERS = [
    "kunal-kushwaha",
    "akshaymarch7",
    "hitesh-choudhary",
    "kamranahmedse",
    "tanaypratap",
    "lohanidamodar",
    "saurabhdaware",
    "singhshivam417",
    "durgesh-kushwaha",
    "amigoscode",
    "in28minutes",
    "navinreddy",
    "Sudarshan-Bhaskar"
]

# Target popular official repositories to find active Java/Spring Boot/System Design developers
TARGET_REPOS = [
    "spring-projects/spring-boot",
    "spring-projects/spring-framework",
    "hibernate/hibernate-orm",
    "apache/kafka",
    "apache/zookeeper",
    "redis/jedis",
    "alibaba/nacos",
    "donnemartin/system-design-primer",
    "amigoscode/spring-boot-fullstack-professional",
    "in28minutes/spring-boot-tutorial",
    "macrozheng/mall",
    "yulanzhi/Spring-Boot-Learning"
]

# Keywords to match Indian locations in user profiles
INDIAN_LOCATION_KEYWORDS = [
    "india", "bharat", "bengaluru", "bangalore", "delhi", "new delhi", "noida", 
    "gurgaon", "gurugram", "mumbai", "pune", "hyderabad", "chennai", "kolkata", 
    "ahmedabad", "jaipur", "indore", "karnataka", "maharashtra", "haryana",
    "up", "uttar pradesh", "gujarat", "rajasthan"
]

headers = {
    "Authorization": f"token {TOKEN}",
    "Accept": "application/vnd.github.v3+json"
}


def load_data():
    if os.path.exists(DATA_FILE):
        try:
            with open(DATA_FILE, "r") as f:
                return json.load(f)
        except Exception as e:
            print(f"Error reading JSON data: {e}")
    return {"followed_users": []}


def save_data(data):
    try:
        with open(DATA_FILE, "w") as f:
            json.dump(data, f, indent=2)
    except Exception as e:
        print(f"Error saving tracking data: {e}")


def migrate_old_data(data):
    """Migrate from old week1/week2 schema to flat followed_users list if needed"""
    if "followed_users" not in data:
        print("Migrating old JSON week1/week2 structure to flat followed_users list...")
        flat_list = []
        now = datetime.utcnow()
        
        # Helper to parse dates or use defaults
        def parse_date(date_str):
            try:
                return datetime.strptime(date_str.split(".")[0], "%Y-%m-%dT%H:%M:%S").isoformat()
            except Exception:
                return now.isoformat()

        # Migrate week1 users
        if "week1" in data:
            for entry in data["week1"]:
                if isinstance(entry, dict) and "username" in entry:
                    flat_list.append({
                        "username": entry["username"],
                        # Treat week1 as followed 1 week ago
                        "followed_on": parse_date(entry.get("followed_on") or (now - timedelta(days=7)).isoformat()),
                        "followed_back": False
                    })
                elif isinstance(entry, str):
                    flat_list.append({
                        "username": entry,
                        "followed_on": (now - timedelta(days=7)).isoformat(),
                        "followed_back": False
                    })
                    
        # Migrate week2 users
        if "week2" in data:
            for entry in data["week2"]:
                if isinstance(entry, dict) and "username" in entry:
                    flat_list.append({
                        "username": entry["username"],
                        # Treat week2 as followed recently
                        "followed_on": parse_date(entry.get("followed_on") or now.isoformat()),
                        "followed_back": False
                    })
                elif isinstance(entry, str):
                    flat_list.append({
                        "username": entry,
                        "followed_on": now.isoformat(),
                        "followed_back": False
                    })
                    
        data = {"followed_users": flat_list}
        save_data(data)
    return data


def get_already_followed(data):
    """All usernames we've followed and are still tracking"""
    followed_set = set()
    if "followed_users" in data:
        for u in data["followed_users"]:
            if isinstance(u, dict) and "username" in u:
                followed_set.add(u["username"])
    return followed_set


def get_my_followers_and_following():
    """Fetch lists of users currently following me or already followed by me directly on GitHub"""
    followers = set()
    following = set()
    
    # 1. Get my followers
    page = 1
    while True:
        url = f"https://api.github.com/user/followers?per_page=100&page={page}"
        resp = requests.get(url, headers=headers)
        if resp.status_code != 200:
            break
        users = resp.json()
        if not users:
            break
        for u in users:
            followers.add(u["login"])
        page += 1
        
    # 2. Get users I am currently following
    page = 1
    while True:
        url = f"https://api.github.com/user/following?per_page=100&page={page}"
        resp = requests.get(url, headers=headers)
        if resp.status_code != 200:
            break
        users = resp.json()
        if not users:
            break
        for u in users:
            following.add(u["login"])
        page += 1
        
    return followers, following


def check_user_profile(username):
    """
    Check if the user profile satisfies:
    1. Active public events in the last 180 days.
    2. Followers count is less than 400 (ensuring high likelihood of follow-back).
    3. Location matches India keywords (or is empty, to not miss potential targets).
    """
    # 1. Fetch user profile data
    profile_url = f"https://api.github.com/users/{username}"
    try:
        profile_resp = requests.get(profile_url, headers=headers)
        if profile_resp.status_code != 200:
            return False
        
        profile = profile_resp.json()
        
        # Filter 1: Check followers count (Target: 2 to 400 followers)
        followers_count = profile.get("followers", 0)
        if followers_count < 2 or followers_count > 400:
            print(f"  [Skip] {username} has {followers_count} followers (Target: 2-400)")
            return False

        # Filter 1b: Ensure user has public repositories (not empty/inactive account)
        public_repos = profile.get("public_repos", 0)
        if public_repos < 1:
            print(f"  [Skip] {username} has 0 public repositories")
            return False

        # Filter 2: Check location matching India
        location = profile.get("location")
        if location:
            loc_lower = location.lower()
            is_indian = any(keyword in loc_lower for keyword in INDIAN_LOCATION_KEYWORDS)
            if not is_indian:
                print(f"  [Skip] {username} location is '{location}' (Not India)")
                return False

        # Filter 2b: Check bio keywords matching our technical developer niche (if bio is present)
        bio = profile.get("bio")
        if bio:
            bio_lower = bio.lower()
            NICHE_KEYWORDS = ["java", "spring", "backend", "developer", "engineer", "coder", "programmer", "fullstack", "btech", "cse", "coding", "software", "student", "devops", "cloud", "database", "sql"]
            is_niche = any(keyword in bio_lower for keyword in NICHE_KEYWORDS)
            if not is_niche:
                print(f"  [Skip] {username} bio '{bio}' does not match developer niche")
                return False
        
        # Filter 3: Check activity in the last 180 days
        events_url = f"https://api.github.com/users/{username}/events/public?per_page=1"
        events_resp = requests.get(events_url, headers=headers)
        if events_resp.status_code != 200:
            return True # Fallback to true if event API fails
            
        events = events_resp.json()
        if not events:
            print(f"  [Skip] {username} has no public activity feed")
            return False
            
        latest_event = events[0]
        created_at_str = latest_event.get("created_at")
        if not created_at_str:
            return False
            
        created_at = datetime.strptime(created_at_str.replace("Z", ""), "%Y-%m-%dT%H:%M:%S")
        if datetime.utcnow() - created_at > timedelta(days=180):
            print(f"  [Skip] {username} inactive for > 180 days (Last: {created_at_str})")
            return False

        return True
    except Exception as e:
        print(f"  [Profile Check Error] for {username}: {e}")
        return False


def star_user_repo(username):
    """Find a repository of the user (preferably non-fork) and star it to increase follow-back rate"""
    url = f"https://api.github.com/users/{username}/repos?per_page=5&sort=updated"
    try:
        resp = requests.get(url, headers=headers)
        if resp.status_code != 200:
            return
        repos = resp.json()
        if not repos:
            return
        # Find a non-fork repo
        target_repo = None
        for r in repos:
            if not r.get("fork"):
                target_repo = r.get("name")
                break
        if not target_repo:
            target_repo = repos[0].get("name") # Fallback to first repo
            
        star_url = f"https://api.github.com/user/starred/{username}/{target_repo}"
        r = requests.put(star_url, headers=headers)
        if r.status_code == 204:
            print(f"  [Star] Successfully starred {username}/{target_repo}")
    except Exception as e:
        print(f"  [Star Error] failed to star repo for {username}: {e}")


def get_recent_stargazers(repo):
    """Fetch the most recent stargazers of a repo by fetching the last page of stargazers list."""
    url = f"https://api.github.com/repos/{repo}/stargazers?per_page=100"
    try:
        resp = requests.get(url, headers=headers)
        if resp.status_code != 200:
            print(f"Error fetching stargazers for {repo}: {resp.status_code}")
            return []
        
        last_page = 1
        if "Link" in resp.headers:
            links = resp.headers["Link"]
            match = re.search(r'page=(\d+)>; rel="last"', links)
            if match:
                last_page = int(match.group(1))
        
        url = f"https://api.github.com/repos/{repo}/stargazers?per_page=100&page={last_page}"
        resp = requests.get(url, headers=headers)
        if resp.status_code != 200:
            return []
        
        users = resp.json()
        stargazers = []
        for item in users:
            if isinstance(item, dict):
                if "login" in item:
                    stargazers.append(item)
                elif "user" in item and isinstance(item["user"], dict) and "login" in item["user"]:
                    stargazers.append(item["user"])
        
        stargazers.reverse()  # Newest first
        return stargazers
    except Exception as e:
        print(f"Error in get_recent_stargazers for {repo}: {e}")
        return []


def follow_users():
    """Mon-Sat: Follow active Indian users from a randomly selected target developer's followers list or a popular repo's stargazers"""
    raw_data = load_data()
    data = migrate_old_data(raw_data)
    
    # Load tracked users from local JSON
    tracked_followed = get_already_followed(data)
    
    # Load my actual followers and current follow list from GitHub API
    print("Fetching active followers/following lists from your account...")
    my_followers, my_following = get_my_followers_and_following()
    
    # Choose strategy: 0 = User followers, 1 = Repo stargazers (configurable via STRATEGY env var)
    strategy_env = os.environ.get("STRATEGY", "").lower()
    if strategy_env == "followers":
        strategy = 0
    elif strategy_env == "stargazers":
        strategy = 1
    else:
        strategy = random.choice([0, 1])
    
    if strategy == 0:
        target_user = random.choice(TARGET_USERS)
        print(f"Strategy: Follow Target User followers. Target selected: {target_user}")
    else:
        target_repo = random.choice(TARGET_REPOS)
        print(f"Strategy: Follow Target Repo stargazers. Target selected: {target_repo}")
        
    print(f"Already tracked: {len(tracked_followed)} users")
    print(f"My current followers: {len(my_followers)} users")
    print(f"I am currently following: {len(my_following)} users")

    page = 1
    followed = 0
    consecutive_empty_pages = 0

    while followed < MAX_FOLLOW and consecutive_empty_pages < 3:
        if strategy == 0:
            url = f"https://api.github.com/users/{target_user}/followers?per_page=50&page={page}"
            resp = requests.get(url, headers=headers)

            if resp.status_code != 200:
                print(f"Error fetching followers for {target_user}: {resp.status_code}")
                break

            users = resp.json()
        else:
            if page > 1:
                # 100 recent stargazers is more than enough for MAX_FOLLOW=30 in one run.
                break
            users = get_recent_stargazers(target_repo)

        if not users:
            consecutive_empty_pages += 1
            page += 1
            continue
        
        consecutive_empty_pages = 0

        for user in users:
            if followed >= MAX_FOLLOW:
                break

            if isinstance(user, dict) and "login" in user:
                username = user["login"]
            else:
                continue

            # Guardrail 1: Skip if we already followed them in previous bot runs
            if username in tracked_followed:
                continue

            # Guardrail 2: Skip if we are already following them on GitHub
            if username in my_following:
                if "followed_users" not in data:
                    data["followed_users"] = []
                data["followed_users"].append({
                    "username": username,
                    "followed_on": datetime.utcnow().isoformat(),
                    "followed_back": True
                })
                save_data(data)
                tracked_followed.add(username)
                continue

            # Guardrail 3: Skip if the user is already following us
            if username in my_followers:
                continue

            # Guardrail 4: Verify profile filters (India location, active, 2-400 follower count)
            print(f"Checking eligibility for {username}...")
            if not check_user_profile(username):
                continue

            # Proceed to follow
            follow_url = f"https://api.github.com/user/following/{username}"
            r = requests.put(follow_url, headers=headers)

            if r.status_code == 204:
                followed += 1
                if "followed_users" not in data:
                    data["followed_users"] = []
                data["followed_users"].append({
                    "username": username,
                    "followed_on": datetime.utcnow().isoformat(),
                    "followed_back": False
                })
                save_data(data)
                tracked_followed.add(username)
                print(f"Successfully Followed ({followed}/{MAX_FOLLOW}): {username}")
                star_user_repo(username)
            elif r.status_code == 304:
                print(f"Already following (304): {username}")
                tracked_followed.add(username)
            else:
                print(f"Failed to follow {username}: {r.status_code}")

            # Safe human-like random pause (20 to 50 seconds)
            wait = random.randint(20, 50)
            print(f"  Waiting {wait}s...")
            time.sleep(wait)

        page += 1

    print(f"Done! Followed {followed} active Indian developers today.")


def unfollow_old_users():
    """
    Sunday: Unfollow users based on precise rules:
    - If they followed back: Keep them for 14 days (2 weeks) then unfollow.
    - If they DID NOT follow back: Keep them for 21 days (3 weeks) then unfollow.
    """
    raw_data = load_data()
    data = migrate_old_data(raw_data)

    if "followed_users" not in data or not data["followed_users"]:
        print("No users tracked to check for unfollowing.")
        return

    print(f"Evaluating {len(data['followed_users'])} tracked users for potential unfollowing...")

    # Fetch latest followers and followings from API
    my_followers, _ = get_my_followers_and_following()

    unfollowed_count = 0
    remaining_users = []
    now = datetime.utcnow()

    for entry in data["followed_users"]:
        username = entry["username"]
        followed_on_str = entry["followed_on"]

        # Parse date safely
        try:
            followed_on = datetime.strptime(followed_on_str.split(".")[0], "%Y-%m-%dT%H:%M:%S")
        except Exception:
            followed_on = now

        # Check if they followed us back
        is_following_back = username in my_followers
        days_followed = (now - followed_on).days

        # Rule evaluation:
        # 1. If followed back: Unfollow after 14 days (2 weeks)
        # 2. If did NOT follow back: Unfollow after 21 days (3 weeks)
        should_unfollow = False
        reason = ""
        if is_following_back:
            if days_followed >= 14:
                should_unfollow = True
                reason = "Followed back - 2 weeks completed"
        else:
            if days_followed >= 21:
                should_unfollow = True
                reason = "Did not follow back - 3 weeks completed"

        if should_unfollow:
            url = f"https://api.github.com/user/following/{username}"
            r = requests.delete(url, headers=headers)

            if r.status_code == 204:
                unfollowed_count += 1
                print(f"Unfollowed: {username} ({reason}, followed for {days_followed} days)")
            else:
                print(f"Failed to unfollow {username} (status: {r.status_code})")
                # Keep in tracking so we can retry next time
                remaining_users.append(entry)

            # Human-like random pause for unfollowing (3 to 10 seconds)
            wait = random.randint(3, 10)
            time.sleep(wait)
        else:
            # Keep in the list (their duration is not reached yet)
            # Update followed_back status if they recently followed back
            if is_following_back:
                entry["followed_back"] = True
            remaining_users.append(entry)

    data["followed_users"] = remaining_users
    save_data(data)
    print(f"Done! Unfollowed {unfollowed_count} users.")


if __name__ == "__main__":
    today = datetime.utcnow().weekday()  # 0=Mon, 6=Sun
    force_mode = os.environ.get("FORCE_MODE", "")

    if force_mode == "follow":
        print("=== FORCE FOLLOW MODE ===")
        follow_users()
    elif force_mode == "unfollow":
        print("=== FORCE UNFOLLOW MODE ===")
        unfollow_old_users()
    elif today == 6:  # Sunday
        print("=== SUNDAY: Unfollow old users ===")
        unfollow_old_users()
    else:  # Mon-Sat
        print("=== FOLLOW MODE ===")
        follow_users()
