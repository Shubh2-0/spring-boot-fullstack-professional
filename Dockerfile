FROM python:3.10-slim

# Set environment variables
ENV PYTHONUNBUFFERED=1 \
    PYTHONDONTWRITEBYTECODE=1 \
    PORT=8000

WORKDIR /app

# Install system dependencies
RUN apt-get update && apt-get install -y --no-install-recommends \
    build-essential \
    libffi-dev \
    libssl-dev \
    && rm -rf /var/lib/apt/lists/*

# Copy requirements and install combined dependencies
COPY automation-dashboard/requirements.txt ./dashboard-reqs.txt
RUN pip install --no-cache-dir -U pip && \
    pip install --no-cache-dir -r ./dashboard-reqs.txt && \
    pip install --no-cache-dir \
    praw \
    instagrapi>=2.8.2 \
    pyotp \
    Pillow \
    google-genai \
    google-generativeai \
    duckduckgo-search

# Copy all projects in the workspace
COPY . .

# Create persistent storage mount directory
RUN mkdir -p /data

EXPOSE 8000

# Start command
CMD ["uvicorn", "automation-dashboard.app:app", "--host", "0.0.0.0", "--port", "8000"]
