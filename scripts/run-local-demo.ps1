# Run from PowerShell on a machine with the web build, packaged JAR and test classes.
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$web = Join-Path $root 'apps/web'
$commerce = Join-Path $root 'services/commerce'
$work = Join-Path $env:TEMP ('commerce-demo-' + [guid]::NewGuid())
$children = @()
$databaseStarted = $false
function Check-Exit { if ($LASTEXITCODE) { throw "Command failed with exit code $LASTEXITCODE" } }
try {
    $requiredPorts = @(56438,17891,17892,17893)
    $listeners = [Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners()
    $busy = @($listeners | Where-Object {
        $_.Port -in $requiredPorts -and $_.Address.ToString() -in @('127.0.0.1','0.0.0.0','::')
    } | Select-Object -ExpandProperty Port -Unique)
    if ($busy.Count -eq $requiredPorts.Count) {
        $page = $null
        try { $page = Invoke-WebRequest -UseBasicParsing 'http://127.0.0.1:17892' -TimeoutSec 3 }
        catch { Write-Verbose "Demo page check failed: $_" }
        if ($page -and $page.Content.Contains('Merchant catalog')) {
            Write-Host 'The demo is already running. Open http://127.0.0.1:17892'
            return
        }
    }
    if ($busy.Count) { throw "Cannot start the demo. Local ports already in use: $($busy -join ', ')." }
    New-Item -ItemType Directory -Path $work | Out-Null
    $env:PGPASSWORD = [guid]::NewGuid().ToString()
    $env:PGPASSWORD | Set-Content -Encoding ascii "$work/admin-password"
    initdb -D "$work/data" -U demo_admin -A scram-sha-256 --encoding=UTF8 --pwfile="$work/admin-password" | Out-Null
    Check-Exit
    Remove-Item -LiteralPath "$work/admin-password"
    pg_ctl -D "$work/data" -l "$work/postgres.log" -o '-h 127.0.0.1 -p 56438' -w start
    if ($LASTEXITCODE) { throw "PostgreSQL could not start. See $work/postgres.log" }
    $databaseStarted = $true
    $pgArgs = @('-X','-v','ON_ERROR_STOP=1','-h','127.0.0.1','-p','56438','-U','demo_admin','-d','postgres')
    foreach ($file in (Get-ChildItem "$commerce/src/main/resources/db/migration/*.sql" | Sort-Object Name)) {
        psql @pgArgs -1 -f $file.FullName | Out-Null
        Check-Exit
    }
    psql @pgArgs -f "$commerce/src/test/sql/discovery_fixture.sql" | Out-Null
    Check-Exit
    $env:CATALOG_DATABASE_PASSWORD = [guid]::NewGuid().ToString()
    "CREATE ROLE demo_reader LOGIN PASSWORD '$env:CATALOG_DATABASE_PASSWORD' IN ROLE commerce_catalog_reader,commerce_cart_editor" | psql @pgArgs | Out-Null
    Check-Exit
    Remove-Item Env:PGPASSWORD
    $env:CATALOG_DATABASE_USER = 'demo_reader'
    $env:CATALOG_DATABASE_URL = 'jdbc:postgresql://127.0.0.1:56438/postgres'
    $env:CATALOG_ISSUER = 'http://127.0.0.1:17891'
    $env:CATALOG_AUDIENCE = 'catalog'
    $env:OIDC_CLIENT_ID = 'browser-fixture'
    $env:OIDC_CLIENT_SECRET = 'test-only'
    $env:WEB_ORIGIN = 'http://127.0.0.1:17892'
    $env:COMMERCE_URL = 'http://127.0.0.1:17893'
    $children += Start-Process node -ArgumentList 'tests/issuer.mjs' -WorkingDirectory $web -WindowStyle Hidden -PassThru
    $children += Start-Process java -ArgumentList '-Dloader.main=commerce.gateway.BrowserFixtureApplication','-Dloader.path=target/test-classes','-cp','target/commerce-0.1.0-SNAPSHOT.jar','org.springframework.boot.loader.launch.PropertiesLauncher','--server.address=127.0.0.1','--server.port=17893' -WorkingDirectory $commerce -WindowStyle Hidden -PassThru -RedirectStandardOutput "$work/backend.log" -RedirectStandardError "$work/backend.err"
    $children += Start-Process node -ArgumentList 'node_modules/next/dist/bin/next','start','-H','127.0.0.1','-p','17892' -WorkingDirectory $web -WindowStyle Hidden -PassThru
    Write-Host "Demo starting at $env:WEB_ORIGIN. Press Ctrl+C to stop. Logs: $work"
    while ($true) {
        foreach ($process in $children) {
            if ($process.HasExited) { throw "Demo process $($process.Id) exited. Check $work" }
        }
        Start-Sleep -Seconds 1
    }
} finally {
    foreach ($process in $children) { if (!$process.HasExited) { $process.Kill() } }
    if ($databaseStarted) { pg_ctl -D "$work/data" -w stop }
}
