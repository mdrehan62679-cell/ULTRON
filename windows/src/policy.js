// What ULTRON must ask about before doing. Enforced here, not left to the AI model.
const RISKY = /\b(delete|remove|erase|format|uninstall|discard|reset|wipe|send|submit|post|publish|share|pay|buy|purchase|order|checkout|transfer|confirm|sign ?out|log ?out|shut ?down|restart|empty recycle bin|don'?t save|replace)\b|हटा|भेज|मिटा/i;
const TERMINAL = /^(powershell|pwsh|cmd|windowsterminal|wt|conhost|wsl|bash|regedit|mmc)$/i;

function isTerminal(screen) {
  return TERMINAL.test(screen?.process || '') || (screen?.window || '').trim() === 'Run';
}

/** Returns a short reason when the action needs the Boss's OK, otherwise null. */
function needsConfirm(name, args = {}, screen = {}, target = '', askAll = false) {
  if (name === 'run_powershell') return 'Run a command on your laptop';
  if (isTerminal(screen) && (name === 'type_text' || name === 'press_keys')) return 'Type into a command window';
  if (name === 'press_keys') {
    const keys = String(args.keys || '').toLowerCase();
    if (/\bdel(ete)?\b/.test(keys)) return 'Press Delete';
    if (/win\s*\+\s*r\b/.test(keys)) return 'Open the Run box';
    if (/enter/.test(keys) && RISKY.test(screen.window || '')) return 'Confirm a sensitive window';
  }
  if (name === 'click' && RISKY.test(target)) return `Click "${target}"`;
  if (name === 'type_text' && /[\r\n]/.test(args.text || '') && args.risky) return 'Type and send';
  if (args.risky) return args.why || 'A step you may not be able to undo';
  if (askAll && ['click', 'type_text', 'press_keys', 'open_app', 'open_url'].includes(name)) return 'Do this step';
  return null;
}

module.exports = { needsConfirm, isTerminal };
