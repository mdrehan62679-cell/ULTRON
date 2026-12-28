# Screen reader and hands for ULTRON. One JSON request per line (base64), one JSON answer per line.
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = New-Object System.Text.UTF8Encoding $false
Add-Type -AssemblyName System.Drawing, System.Windows.Forms, UIAutomationClient, UIAutomationTypes, WindowsBase
Add-Type -TypeDefinition @'
using System;
using System.Text;
using System.Threading;
using System.Runtime.InteropServices;
public static class Hands {
  [StructLayout(LayoutKind.Sequential)] public struct MOUSEINPUT { public int dx, dy; public uint data, flags, time; public IntPtr extra; }
  [StructLayout(LayoutKind.Sequential)] public struct KEYBDINPUT { public ushort vk, scan; public uint flags, time; public IntPtr extra; }
  [StructLayout(LayoutKind.Explicit)] public struct UNION { [FieldOffset(0)] public MOUSEINPUT mi; [FieldOffset(0)] public KEYBDINPUT ki; }
  [StructLayout(LayoutKind.Sequential)] public struct INPUT { public uint type; public UNION u; }
  [DllImport("user32.dll")] static extern uint SendInput(uint n, INPUT[] i, int size);
  [DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
  [DllImport("user32.dll")] public static extern bool SetCursorPos(int x, int y);
  [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
  [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
  [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
  [DllImport("user32.dll", CharSet=CharSet.Unicode)] public static extern int GetWindowText(IntPtr h, StringBuilder s, int n);
  static void Send(INPUT i) { if (SendInput(1, new[]{i}, Marshal.SizeOf(typeof(INPUT))) != 1) throw new Exception("Windows blocked the input (an administrator window may be in front)"); }
  public static void Mouse(uint flags, int data) { var i = new INPUT{type=0}; i.u.mi.flags = flags; i.u.mi.data = unchecked((uint)data); Send(i); }
  public static void Key(ushort vk, bool up, bool extended) { var i = new INPUT{type=1}; i.u.ki.vk = vk; i.u.ki.flags = (up ? 2u : 0u) | (extended ? 1u : 0u); Send(i); }
  public static void Text(string s) {
    foreach (char c in s) {
      if (c == '\r') continue;
      if (c == '\n') { Key(13, false, false); Key(13, true, false); }
      else { var d = new INPUT{type=1}; d.u.ki.scan = c; d.u.ki.flags = 4; Send(d); d.u.ki.flags = 6; Send(d); }
      Thread.Sleep(4);
    }
  }
}
'@
[void][Hands]::SetProcessDPIAware()
$AE = [System.Windows.Automation.AutomationElement]
$keys = @{ enter=13; return=13; tab=9; esc=27; escape=27; space=32; backspace=8; delete=46; del=46; insert=45; home=36; end=35; pageup=33; pagedown=34
  left=37; up=38; right=39; down=40; ctrl=17; control=17; alt=18; shift=16; win=91; windows=91; printscreen=44
  volumemute=173; volumedown=174; volumeup=175; medianext=176; mediaprevious=177; playpause=179
  ';'=186; '='=187; ','=188; '-'=189; '.'=190; '/'=191 }
1..12 | ForEach-Object { $keys["f$_"] = 111 + $_ }
$extended = @(33,34,35,36,37,38,39,40,45,46,91)

# Without these, ordinary Windows programs (Notepad, dialogs, older apps) read as empty. Windows
# only accepts the registration once UI Automation has already been used, so it happens on first look.
$script:providerState = 'not tried'
function Register-Providers($root) {
  if ($script:providerState -eq 'ok') { return }
  try {
    [void]$root.FindAll([System.Windows.Automation.TreeScope]::Descendants, [System.Windows.Automation.Condition]::TrueCondition)
    $providers = [System.Reflection.Assembly]::Load('UIAutomationClientsideProviders, Version=4.0.0.0, Culture=neutral, PublicKeyToken=31bf3856ad364e35')
    [System.Windows.Automation.ClientSettings]::RegisterClientSideProviderAssembly($providers.GetName())
    $script:providerState = 'ok'
  } catch { $script:providerState = "failed: $($_.Exception.Message)" }
}

function Get-Front {
  $h = [Hands]::GetForegroundWindow()
  $title = New-Object System.Text.StringBuilder 300
  [void][Hands]::GetWindowText($h, $title, 300)
  $procId = 0
  [void][Hands]::GetWindowThreadProcessId($h, [ref]$procId)
  $p = Get-Process -Id $procId -ErrorAction SilentlyContinue
  @{ hwnd = $h.ToInt64(); window = $title.ToString(); process = "$($p.ProcessName)" }
}

function Get-Elements($root, $list, $limit) {
  if (-not $root) { return }
  $found = $root.FindAll([System.Windows.Automation.TreeScope]::Descendants, [System.Windows.Automation.Condition]::TrueCondition)
  foreach ($e in $found) {
    if ($list.Count -ge $limit) { break }
    # A window can change while it is being read; skip whatever has just vanished.
    try { $c = $e.Current } catch { continue }
    if ($c.IsOffscreen) { continue }
    $r = $c.BoundingRectangle
    if ($r.IsEmpty -or $r.Width -lt 2 -or $r.Height -lt 2) { continue }
    $type = $c.ControlType.ProgrammaticName -replace '^ControlType\.', ''
    $name = "$($c.Name)"
    $value = ''
    $pattern = $null
    if (-not $c.IsPassword) {
      try {
        if ($e.TryGetCurrentPattern([System.Windows.Automation.ValuePattern]::Pattern, [ref]$pattern)) { $value = "$($pattern.Current.Value)" }
        elseif ($type -in 'Edit', 'Document' -and $e.TryGetCurrentPattern([System.Windows.Automation.TextPattern]::Pattern, [ref]$pattern)) { $value = "$($pattern.DocumentRange.GetText(200))" }
      } catch { }
    }
    if (-not $name -and -not $value -and $type -notin 'Edit', 'Document', 'ComboBox') { continue }
    if ($type -in 'Pane', 'Group', 'Custom' -and -not $value) { continue }
    if ($c.IsPassword) { $name = "$name (password field)" }
    [void]$list.Add(@{ id = $list.Count + 1; type = $type
      name = $name.Substring(0, [Math]::Min(120, $name.Length)); value = $value.Substring(0, [Math]::Min(200, $value.Length))
      x = [int]($r.X + $r.Width / 2); y = [int]($r.Y + $r.Height / 2) })
  }
}

function Get-Screenshot($bounds) {
  $full = New-Object System.Drawing.Bitmap $bounds.Width, $bounds.Height
  $g = [System.Drawing.Graphics]::FromImage($full)
  try { $g.CopyFromScreen(0, 0, 0, 0, $full.Size) } finally { $g.Dispose() }
  $w = [Math]::Min(1280, $bounds.Width)
  $h = [int]($bounds.Height * $w / $bounds.Width)
  $small = New-Object System.Drawing.Bitmap $full, $w, $h
  $stream = New-Object System.IO.MemoryStream
  $small.Save($stream, [System.Drawing.Imaging.ImageFormat]::Jpeg)
  $full.Dispose(); $small.Dispose()
  [Convert]::ToBase64String($stream.ToArray())
}

function Invoke-Op($q) {
  switch ($q.op) {
    'observe' {
      $bounds = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
      $front = Get-Front
      $list = New-Object System.Collections.ArrayList
      $problem = ''
      try {
        Register-Providers $AE::FromHandle([IntPtr]$front.hwnd)
        $root = $AE::FromHandle([IntPtr]$front.hwnd)
        Get-Elements $root $list 140
        if (-not $list.Count) {
          $n = $root.FindAll([System.Windows.Automation.TreeScope]::Descendants, [System.Windows.Automation.Condition]::TrueCondition).Count
          $problem = "nothing readable in $($root.Current.ClassName): $n elements, providers $script:providerState"
        }
      } catch { $problem = "$($_.Exception.Message) $($_.InvocationInfo.PositionMessage)" }
      try {
        $bar = New-Object System.Windows.Automation.PropertyCondition($AE::ClassNameProperty, 'Shell_TrayWnd')
        Get-Elements $AE::RootElement.FindFirst([System.Windows.Automation.TreeScope]::Children, $bar) $list 170
      } catch { }
      $image = ''
      try { $image = Get-Screenshot $bounds } catch { }
      return @{ window = $front.window; process = $front.process; hwnd = $front.hwnd; width = $bounds.Width; height = $bounds.Height; elements = @($list); image = $image; problem = $problem }
    }
    'at' {
      try { $e = $AE::FromPoint((New-Object System.Windows.Point($q.x, $q.y))); return @{ name = "$($e.Current.Name)" } } catch { return @{ name = '' } }
    }
    'focus' { [void][Hands]::SetForegroundWindow([IntPtr][long]$q.hwnd); Start-Sleep -Milliseconds 120; return @{} }
    'click' {
      [void][Hands]::SetCursorPos($q.x, $q.y)
      Start-Sleep -Milliseconds 60
      $down, $up = if ($q.button -eq 'right') { 8, 16 } else { 2, 4 }
      $times = if ($q.double) { 2 } else { 1 }
      for ($i = 0; $i -lt $times; $i++) { [Hands]::Mouse($down, 0); [Hands]::Mouse($up, 0); Start-Sleep -Milliseconds 70 }
      Start-Sleep -Milliseconds 600
      return @{}
    }
    'type_text' { [Hands]::Text([string]$q.text); Start-Sleep -Milliseconds 300; return @{} }
    'press_keys' {
      $codes = foreach ($part in ([string]$q.keys).ToLower().Split('+')) {
        $k = $part.Trim()
        if ($keys.ContainsKey($k)) { $keys[$k] }
        elseif ($k -match '^[a-z0-9]$') { [int][char]$k.ToUpper() }
        else { throw "Unknown key: $k" }
      }
      $codes = @($codes)
      try { foreach ($c in $codes) { [Hands]::Key($c, $false, ($extended -contains $c)) } }
      finally { [array]::Reverse($codes); foreach ($c in $codes) { [Hands]::Key($c, $true, ($extended -contains $c)) } }
      Start-Sleep -Milliseconds 500
      return @{}
    }
    'scroll' {
      $bounds = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
      [void][Hands]::SetCursorPos([int]($bounds.Width / 2), [int]($bounds.Height / 2))
      $n = if ($q.amount) { [Math]::Min(20, [Math]::Max(1, [int]$q.amount)) } else { 5 }
      $sign = if ($q.direction -eq 'up') { 1 } else { -1 }
      [Hands]::Mouse(0x800, 120 * $n * $sign)
      Start-Sleep -Milliseconds 500
      return @{}
    }
    'open_app' {
      $name = ([string]$q.name).Trim()
      $apps = @(Get-StartApps)
      $app = $apps | Where-Object { $_.Name -eq $name } | Select-Object -First 1
      if (-not $app) { $app = $apps | Where-Object { $_.Name.ToLower().Contains($name.ToLower()) } | Sort-Object { $_.Name.Length } | Select-Object -First 1 }
      if (-not $app) { throw "No installed app is called $name" }
      Start-Process explorer.exe "shell:AppsFolder\$($app.AppID)"
      Start-Sleep -Seconds 2
      return @{ opened = $app.Name }
    }
    'open_url' {
      $url = [string]$q.url
      if ($url -notmatch '^https?://') { throw 'Only web addresses can be opened' }
      Start-Process $url
      Start-Sleep -Seconds 3
      return @{}
    }
    'run_powershell' {
      $code = [Convert]::ToBase64String([System.Text.Encoding]::Unicode.GetBytes("`$ProgressPreference = 'SilentlyContinue'`n" + [string]$q.command))
      $out = [System.IO.Path]::GetTempFileName()
      $err = [System.IO.Path]::GetTempFileName()
      $p = Start-Process powershell.exe -ArgumentList '-NoProfile', '-NonInteractive', '-EncodedCommand', $code -WindowStyle Hidden -PassThru -RedirectStandardOutput $out -RedirectStandardError $err
      if (-not $p.WaitForExit(45000)) { $p.Kill(); throw 'The command ran for more than 45 seconds and was stopped' }
      $text = "$(Get-Content $out -Raw)`n$(Get-Content $err -Raw)".Trim()
      Remove-Item $out, $err -Force
      return @{ output = $text.Substring(0, [Math]::Min(4000, $text.Length)) }
    }
    default { throw "Unknown request $($q.op)" }
  }
}

while ($null -ne ($line = [Console]::In.ReadLine())) {
  $id = 0
  try {
    $q = [System.Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($line.Trim())) | ConvertFrom-Json
    $id = $q.id
    $answer = @{ id = $id; result = (Invoke-Op $q) }
  } catch {
    $answer = @{ id = $id; error = "$($_.Exception.Message)" }
  }
  [Console]::Out.WriteLine((ConvertTo-Json $answer -Compress -Depth 6))
}
