"""ULTRON Island for Windows: an iPhone-style floating pill on your laptop.

One click -> ULTRON opens with a chat bar. Chat is free & keyless (the same public
lanes the phone uses). The speaker button reads the answer aloud (Windows TTS).
Run:  python ultron_island.py      (or build ULTRON-Island.exe with build-exe.bat)
Close: right-click the pill -> Quit.
"""
import json
import threading
import urllib.parse
import urllib.request
import tkinter as tk

LANE = "https://text.pollinations.ai"
HISTORY = []


def ask_free(prompt: str) -> str:
    url = LANE + "/" + urllib.parse.quote(prompt[:2000]) + "?model=openai-fast&referrer=ultron-island"
    try:
        req = urllib.request.Request(url, headers={"Accept": "text/plain", "User-Agent": "ULTRON-Island/1.0"})
        with urllib.request.urlopen(req, timeout=90) as r:
            text = r.read().decode("utf-8", "replace").strip()
            return text if text and not text.startswith('{"error') else "(Free lane busy — thodi der baad try karo.)"
    except Exception as e:  # noqa: BLE001
        return f"(Connect fail: {e})"


def speak(text: str) -> None:
    try:
        import subprocess
        escaped = text.replace("'", "''")[:600]
        subprocess.Popen(  # noqa: S603
            ["powershell", "-NoProfile", "-Command",
             f"Add-Type -AssemblyName System.Speech;"
             f"$s=New-Object System.Speech.Synthesis.SpeechSynthesizer;"
             f"$s.Rate=1;$s.Speak('{escaped}')"],
            creationflags=0x08000000,
        )
    except Exception:
        pass


class Island(tk.Tk):
    def __init__(self) -> None:
        super().__init__()
        self.overrideredirect(True)
        self.attributes("-topmost", True)
        self.configure(bg="black")
        self.geometry("+40+10")

        self.pill = tk.Frame(self, bg="#0a1c33", highlightbackground="#00e5ff",
                             highlightthickness=1, bd=0)
        tk.Label(self.pill, text="\u25cf ULTRON", fg="#bfe3ff", bg="#0a1c33",
                 font=("Segoe UI", 10, "bold"), padx=14, pady=7).pack(side="left")
        tk.Label(self.pill, text="  \u2b06  open", fg="#5f7f9d", bg="#0a1c33",
                 font=("Segoe UI", 9), padx=(0, 10)).pack(side="left")
        self.pill.pack()

        self.panel = tk.Frame(self, bg="#0a1c33", highlightbackground="#00e5ff", highlightthickness=1)
        self.chat = tk.Text(self.panel, height=14, width=64, bg="#0b1626", fg="#eaf6ff",
                            insertbackground="#00e5ff", wrap="word",
                            font=("Segoe UI", 10), state="disabled", padx=10, pady=8)
        self.chat.pack(fill="both", expand=True, padx=8, pady=(8, 4))
        row = tk.Frame(self.panel, bg="#0a1c33")
        self.entry = tk.Entry(row, bg="#12243d", fg="#eaf6ff", insertbackground="#00e5ff",
                              relief="flat", font=("Segoe UI", 11))
        self.entry.pack(side="left", fill="x", expand=True, padx=(8, 6), ipady=6)
        self.entry.bind("<Return>", lambda _e: self.send())
        tk.Button(row, text="Chat \u2192", command=self.send, bg="#123a5c", fg="#bfe3ff",
                  relief="flat", font=("Segoe UI", 10, "bold"), padx=10).pack(side="left")
        tk.Button(row, text="\U0001F50A Voice", command=self.speak_last, bg="#123a5c", fg="#bfe3ff",
                  relief="flat", font=("Segoe UI", 10), padx=10).pack(side="left", padx=6)
        tk.Button(row, text="\u2715", command=self.close_panel, bg="#3a1231", fg="#ffb0c8",
                  relief="flat", font=("Segoe UI", 10, "bold"), padx=8).pack(side="left")
        row.pack(fill="x", padx=0, pady=(0, 8))
        self.panel.pack_forget()

        self.pill.bind("<Button-1>", self.toggle)
        self.pill.bind("<Button-3>", self.quit_app)
        self.open_state = False
        self.say("ULTRON Island ready. Pill par click karo — chat ya voice, Boss. (Quit: right-click)")

    # ---- helpers -----------------------------------------------------------
    def say(self, text: str) -> None:
        self.chat.configure(state="normal")
        self.chat.insert("end", f"ULTRON: {text}\n\n")
        self.chat.configure(state="disabled")
        self.chat.see("end")
        self._last = text

    def toggle(self, _event=None) -> None:
        self.open_state = not self.open_state
        if self.open_state:
            self.panel.pack()
        else:
            self.panel.pack_forget()
        self.update_idletasks()

    def close_panel(self) -> None:
        self.open_state = False
        self.panel.pack_forget()

    def quit_app(self, _event=None) -> None:
        self.destroy()

    def send(self) -> None:
        q = self.entry.get().strip()
        if not q:
            return
        self.entry.delete(0, "end")
        self.chat.configure(state="normal")
        self.chat.insert("end", f"BOSS: {q}\n")
        self.chat.configure(state="disabled")
        HISTORY.append(q)
        threading.Thread(target=self._think, args=(q,), daemon=True).start()

    def _think(self, question: str) -> None:
        context = "\n".join(f"Boss: {h}" for h in HISTORY[-4:])
        prompt = (f"You are ULTRON, the Boss's personal assistant on his laptop. "
                  f"Reply in his language (Hinglish/Hindi/English), short and useful.\n"
                  f"{context}\nBoss: {question}"[:3000])
        answer = ask_free(prompt)
        HISTORY.append(answer)
        self.after(0, lambda: self.say(answer))

    def speak_last(self) -> None:
        text = getattr(self, "_last", "")
        if text:
            speak(text)


if __name__ == "__main__":
    Island().mainloop()
