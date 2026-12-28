Add-Type -AssemblyName UIAutomationClient, UIAutomationTypes
Add-Type 'using System;using System.Runtime.InteropServices;public static class W{[DllImport("user32.dll")]public static extern IntPtr GetForegroundWindow();}'
$AE = [System.Windows.Automation.AutomationElement]
Start-Process notepad; Start-Sleep 5
function Probe($label) {
  $h = [W]::GetForegroundWindow()
  $root = $AE::FromHandle($h)
  Write-Output "$label root=$($root.Current.ClassName) '$($root.Current.Name)'"
  $all = $root.FindAll('Descendants', [System.Windows.Automation.Condition]::TrueCondition)
  Write-Output "$label plain=$($all.Count)"
  $all | ForEach-Object { "  $($_.Current.ControlType.ProgrammaticName) off=$($_.Current.IsOffscreen) '$($_.Current.Name)' $($_.Current.ClassName)" } | Select-Object -First 12
  $w = [System.Windows.Automation.TreeWalker]::RawViewWalker.GetFirstChild($root)
  $n = 0; while ($w) { $n++; $w = [System.Windows.Automation.TreeWalker]::RawViewWalker.GetNextSibling($w) }
  Write-Output "$label rawChildren=$n"
}
Probe 'before'
$asm = [System.Reflection.Assembly]::Load('UIAutomationClientsideProviders, Version=4.0.0.0, Culture=neutral, PublicKeyToken=31bf3856ad364e35')
try { [System.Windows.Automation.ClientSettings]::RegisterClientSideProviderAssembly($asm.GetName()); Write-Output 'registered' } catch { Write-Output "register failed: $($_.Exception.Message)" }
Probe 'after'
Stop-Process -Name notepad -Force
