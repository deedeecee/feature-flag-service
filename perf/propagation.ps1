# Measures how long an admin change takes to reach an SSE client (PUT sent -> event received).
# Run from the project root:
#   powershell -NoProfile -ExecutionPolicy Bypass -File perf/propagation.ps1
# Optional environment variables: ADMIN, CLIENT (API keys; defaults are the dev keys).
$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.Net.Http

$base   = "http://localhost:8080"
$admin  = if ($env:ADMIN)  { $env:ADMIN }  else { "dev-admin-key" }
$client = if ($env:CLIENT) { $env:CLIENT } else { "dev-client-key" }
$key    = "prop-test"
$rounds = 23
$recvFile = Join-Path $env:TEMP "sse_recv.txt"
if (Test-Path $recvFile) { Remove-Item $recvFile }

function FlagJson($enabled) {
    return (@{ key = $key; name = "Propagation test"; enabled = $enabled; rolloutPercentage = 100 } | ConvertTo-Json)
}
$adminHeaders = @{ "X-API-Key" = $admin }

try {
    Invoke-RestMethod -Method Post -Uri "$base/admin/flags" -Headers $adminHeaders -ContentType "application/json" -Body (FlagJson $true) | Out-Null
} catch { }

$job = Start-Job -ArgumentList $base, $client, $recvFile -ScriptBlock {
    param($base, $client, $recvFile)
    Add-Type -AssemblyName System.Net.Http
    $http = New-Object System.Net.Http.HttpClient
    $http.Timeout = [TimeSpan]::FromMinutes(10)
    $request = New-Object System.Net.Http.HttpRequestMessage([System.Net.Http.HttpMethod]::Get, "$base/stream?api_key=$client")
    $response = $http.SendAsync($request, [System.Net.Http.HttpCompletionOption]::ResponseHeadersRead).Result
    $reader = New-Object System.IO.StreamReader($response.Content.ReadAsStreamAsync().Result)
    while ($true) {
        $line = $reader.ReadLine()
        if ($null -eq $line) { break }
        if ($line -like "event:*flag-change*") {
            [DateTime]::UtcNow.Ticks | Out-File -Append -Encoding ascii $recvFile
        }
    }
}
Start-Sleep -Seconds 2

$results = @()
$enabled = $false
for ($i = 1; $i -le $rounds; $i++) {
    $sent = [DateTime]::UtcNow.Ticks
    Invoke-RestMethod -Method Put -Uri "$base/admin/flags/$key" -Headers $adminHeaders -ContentType "application/json" -Body (FlagJson $enabled) | Out-Null

    $deadline = (Get-Date).AddSeconds(5)
    while ((Get-Date) -lt $deadline) {
        if ((Test-Path $recvFile) -and (@(Get-Content $recvFile).Count -ge $i)) { break }
        Start-Sleep -Milliseconds 5
    }
    if (-not (Test-Path $recvFile) -or (@(Get-Content $recvFile).Count -lt $i)) {
        Write-Host "Round ${i}: no event within 5 s"
        continue
    }
    $recv = [long](Get-Content $recvFile)[$i - 1]
    $results += [math]::Round(($recv - $sent) / 10000.0, 1)
    $enabled = -not $enabled
    Start-Sleep -Milliseconds 300
}
Stop-Job $job
Remove-Job $job -Force
if (Test-Path $recvFile) { Remove-Item $recvFile }

# Clean up the test flag
try { Invoke-RestMethod -Method Delete -Uri "$base/admin/flags/$key" -Headers $adminHeaders | Out-Null } catch { }

$measured = @($results | Select-Object -Skip 3 | Sort-Object)   # discard 3 warm-up rounds
if ($measured.Count -eq 0) { Write-Host "No measurements"; exit 1 }
$p95 = $measured[[math]::Min($measured.Count - 1, [math]::Ceiling(0.95 * $measured.Count) - 1)]
Write-Host ("Rounds measured: {0}" -f $measured.Count)
Write-Host ("min {0} ms | median {1} ms | p95 {2} ms | max {3} ms" -f $measured[0], $measured[[math]::Floor($measured.Count / 2)], $p95, $measured[-1])
