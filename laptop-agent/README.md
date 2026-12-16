# ULTRON laptop agent

1. Install Python 3.9 or newer on the Windows laptop.
2. In this folder run `python ultron_agent.py`. Allow it through the firewall for **private** networks only.
3. In ULTRON open **V6 Hub > Laptop** and enter the printed address and token.
4. Ask for a command, then say **"approve laptop"**.

Commands run as your Windows user (not sandboxed). Requests and replies are signed with the token
but not encrypted, so use it on your own Wi-Fi only. Delete `.ultron_agent_token` in your user
folder to get a new token.

Ollama (optional): set the `OLLAMA_HOST=0.0.0.0` environment variable, restart Ollama, and enter
`http://<laptop-ip>:11434` in **V6 Hub > Models**. Ollama has no password, so keep it on private networks.
