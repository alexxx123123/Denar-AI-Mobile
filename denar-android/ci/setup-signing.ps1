# Run on your own Windows PC. Never paste the private values into chat or source code.
$ErrorActionPreference = 'Stop'
$repo = 'alexxx123123/Denar-AI-Mobile'
$dir = Join-Path $env:LOCALAPPDATA 'DenarAndroidSigning'
$pfx = Join-Path $dir 'denar-android.pfx'
$protected = Join-Path $dir 'password.dpapi'
New-Item -ItemType Directory -Path $dir -Force | Out-Null
if ((Test-Path $pfx) -ne (Test-Path $protected)) {
    throw 'Incomplete existing signing backup. Do not overwrite it; restore the matching PFX and password first.'
}
if (-not (Test-Path $pfx)) {
    $bytes = New-Object byte[] 32
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    $password = [BitConverter]::ToString($bytes).Replace('-','').ToLowerInvariant()
    $secure = ConvertTo-SecureString $password -AsPlainText -Force
    $cert = New-SelfSignedCertificate -Type Custom -Subject 'CN=Denar AI Android' -FriendlyName 'Denar Android Signing' -KeyAlgorithm RSA -KeyLength 3072 -KeyUsage DigitalSignature -KeyExportPolicy Exportable -HashAlgorithm SHA256 -CertStoreLocation 'Cert:\CurrentUser\My' -NotAfter (Get-Date).AddYears(30)
    $secure | ConvertFrom-SecureString | Set-Content -LiteralPath $protected
    Export-PfxCertificate -Cert $cert -FilePath $pfx -Password $secure -ChainOption EndEntityCertOnly | Out-Null
} else {
    $secure = Get-Content -LiteralPath $protected | ConvertTo-SecureString
    $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try { $password = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
}
$certs = @( (Get-PfxData -FilePath $pfx -Password $secure).EndEntityCertificates )
if ($certs.Count -ne 1) { throw 'Expected exactly one signing certificate.' }
$sha1 = $certs[0].Thumbprint.ToUpperInvariant()
$values = [ordered]@{
    DENAR_ANDROID_KEYSTORE_BASE64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes($pfx))
    DENAR_ANDROID_STORE_PASSWORD = $password
    DENAR_ANDROID_SIGNING_SHA1 = $sha1
}
$gh = Get-Command gh -ErrorAction SilentlyContinue
if ($gh) {
    $login = gh api user --jq '.login' 2>$null
    if ($LASTEXITCODE -ne 0 -or $login -ne 'alexxx123123') { $gh = $null }
}
if ($gh) {
    foreach ($name in $values.Keys) {
        $values[$name] | gh secret set $name --repo $repo
        if ($LASTEXITCODE -ne 0) { throw "Could not set $name. Re-run after fixing access." }
    }
} else {
    Write-Host 'Manual GitHub Secrets setup. Confirm you are signed in as alexxx123123. Disable Windows clipboard history and cloud clipboard sync before continuing.'
    Read-Host 'Press Enter when ready (do not type any private values)' | Out-Null
    try {
        foreach ($name in $values.Keys) {
            Set-Clipboard -Value $values[$name]
            Start-Process "https://github.com/$repo/settings/secrets/actions/new"
            Write-Host "Name: $name. Paste the value already in your clipboard, then click Add secret."
            Read-Host 'Press Enter only after saving the secret' | Out-Null
        }
    } finally { Set-Clipboard -Value ' ' }
}
Write-Host "Public SHA-1: $sha1"
Write-Host "Google Cloud: create an Android OAuth client in denar-ai, package ai.denar.mobile, SHA-1 above (colon-separated if requested)."
Write-Host "Keep a private backup of $pfx AND the password in a trusted password manager or encrypted vault. password.dpapi is recoverable only on this Windows account."
Write-Host 'To store the password in your password manager, the next step copies it temporarily. Do not paste it into chat.'
if ((Read-Host 'Copy password to clipboard for private backup? Type YES') -ceq 'YES') {
    try { Set-Clipboard -Value $password; Read-Host 'Save password in your private password manager, then press Enter' | Out-Null } finally { Set-Clipboard -Value ' ' }
}
$values.Clear()
$password = $null
Write-Host 'Signing setup finished. Tell Denar you have added the three secrets and registered the new Android OAuth fingerprint.'
