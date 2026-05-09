# Sandboxed execution environment for the agent's dangerous tools.
#
# This container is disposable. It gets created, used, and thrown away.
# Even if a prompt injection tricks the agent into running malicious code,
# the damage is contained here — your actual machine is untouched.
#
# What's INSIDE the sandbox:  shell access, file read/write, Node.js
# What's OUTSIDE the sandbox: your filesystem, your API keys, your life

FROM node:21-slim

# Install basic tools the agent might need
RUN apt-get update && apt-get install -y --no-install-recommends \
    curl \
    jq \
    python3 \
    python3-pip \
    git \
    tree \
    && rm -rf /var/lib/apt/lists/*

# Install pptxgenjs for presentation creation
RUN npm install -g pptxgenjs

# Create a workspace the agent can write to
RUN mkdir -p /workspace /workspace/presentations
WORKDIR /workspace

# Non-root user — even inside the container, don't run as root
RUN useradd -m -s /bin/bash agent
RUN chown -R agent:agent /workspace
USER agent

# Keep the container alive so we can exec commands into it
CMD ["tail", "-f", "/dev/null"]
