[CmdletBinding(SupportsShouldProcess=$true)]
param(
    [Parameter(Mandatory)][ipaddress]$PC,
    [Parameter(Mandatory)][ipaddress]$Phone,
    [Parameter(Mandatory)][string]$Program
)
$ErrorActionPreference = 'Stop'
foreach ($address in @($PC,$Phone)) {
    $bytes = $address.GetAddressBytes()
    if ($bytes.Length -ne 4 -or $bytes[0] -ne 100 -or $bytes[1] -lt 64 -or $bytes[1] -gt 127) {
        throw 'Expected Tailscale IPv4 addresses.'
    }
}
if ($PC.Equals($Phone)) {throw 'Choose two different devices.'}
$null = Get-NetIPAddress -InterfaceAlias Tailscale -AddressFamily IPv4 -IPAddress $PC.IPAddressToString
$file = Get-Item -LiteralPath $Program
if ($file.Name -ne 'LizeBridge.exe' -or $file.PSIsContainer) {throw 'Expected LizeBridge.exe.'}
if ($PSCmdlet.ShouldProcess($file.FullName,'Allow the specified phone over Tailscale TCP 18768')) {
    New-NetFirewallRule -Name 'LizeRemote-Phone-v1' -DisplayName 'LIZE Remote - Phone via Tailscale' -Program $file.FullName `
        -Direction Inbound -InterfaceAlias 'Tailscale' -Protocol TCP -LocalPort 18768 -LocalAddress $PC.IPAddressToString `
        -RemoteAddress $Phone.IPAddressToString -Profile Any -Action Allow -EdgeTraversalPolicy Block -Enabled True
}
