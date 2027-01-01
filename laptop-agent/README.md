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

## Windows easy install (no typing)

- **install-windows.bat** double-click karo → agent `C:\Users\<you>\ULTRON-Laptop` mein copy
  hota hai, desktop shortcut banta hai, aur agent pehli baar khud start ho jata hai.
  (Python 3.9+ chahiye, ek baar python.org se "Add to PATH" ke saath install karo.)
- **Asli single-file .exe chahiye?** `build-exe.bat` ek baar chalao → `dist\ULTRON-Laptop.exe`
  ban jata hai; us exe ko kahin bhi copy karke double-click kar sakte ho (Python ki zaroorat nahi).
- **Start-ULTRON-Agent.bat** — bina install, seedha run.

## Free AI on the laptop (DeepSeek-R1, open weights)

1. Ollama install karo (ollama.com), phir: `ollama pull deepseek-r1:7b`
2. `OLLAMA_HOST=0.0.0.0` set karke Ollama restart karo.
3. ULTRON > V6 Hub > Models mein `http://<laptop-ip>:11434` daalo.
   Asli DeepSeek-R1 reasoning model, free, no API key — ULTRON khud use karega.
