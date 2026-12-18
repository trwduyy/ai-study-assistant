<#
.SYNOPSIS
    Khoi dong nhanh ban Demo AI Study Assistant (Phuong an A: Docker MySQL + Backend JAR + Desktop App).
.EXAMPLE
    .\start-demo.ps1
#>

[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"
$RepoRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $RepoRoot

function Write-Step {
    param([string]$Message)
    Write-Host "`n==> $Message" -ForegroundColor Cyan
}

function Load-DotEnv {
    param([string]$EnvPath)
    if (-not (Test-Path $EnvPath)) {
        Write-Warning "Khong tim thay file .env tai $EnvPath. Se dung gia tri mac dinh trong application.yml."
        return
    }
    foreach ($rawLine in Get-Content $EnvPath -Encoding UTF8) {
        $line = $rawLine.Trim()
        if (-not $line -or $line.StartsWith("#")) {
            continue
        }
        $eqIndex = $line.IndexOf("=")
        if ($eqIndex -lt 1) {
            continue
        }
        $key = $line.Substring(0, $eqIndex).Trim()
        $value = $line.Substring($eqIndex + 1).Trim()
        if (($value.StartsWith('"') -and $value.EndsWith('"')) -or ($value.StartsWith("'") -and $value.EndsWith("'"))) {
            if ($value.Length -ge 2) {
                $value = $value.Substring(1, $value.Length - 2)
            }
        }
        [Environment]::SetEnvironmentVariable($key, $value, "Process")
    }
    Write-Host "Da nap bien moi truong tu .env" -ForegroundColor Green
}

function Test-TcpPort {
    param(
        [string]$ComputerName = "127.0.0.1",
        [int]$Port
    )
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $async = $client.BeginConnect($ComputerName, $Port, $null, $null)
        $connected = $async.AsyncWaitHandle.WaitOne(1000, $false)
        if (-not $connected) {
            return $false
        }
        $client.EndConnect($async)
        return $true
    }
    catch {
        return $false
    }
    finally {
        $client.Dispose()
    }
}

Write-Host "=============================================" -ForegroundColor Magenta
Write-Host "  AI STUDY ASSISTANT - DEMO LAUNCHER (v1.0)  " -ForegroundColor Magenta
Write-Host "=============================================" -ForegroundColor Magenta

# 1. Nap bien moi truong tu .env
Write-Step "1/4 - Doc cau hinh .env"
Load-DotEnv -EnvPath (Join-Path $RepoRoot ".env")

$mysqlPort = 3307
if ($env:MYSQL_PORT) {
    [int]$mysqlPort = $env:MYSQL_PORT
}

# 2. Khoi dong MySQL bang Docker Compose
Write-Step "2/4 - Khoi dong MySQL 8.0 (Docker Compose)"
if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
    throw "Khong tim thay lenh 'docker'. Vui long mo Docker Desktop truoc khi chay script."
}

docker compose up -d
if ($LASTEXITCODE -ne 0) {
    throw "Chay 'docker compose up -d' that bai. Hay kiem tra Docker Desktop da khoi dong chua."
}

Write-Host "Dang cho MySQL san sang tren cong $mysqlPort..." -NoNewline
$mysqlReady = $false
for ($i = 0; $i -lt 60; $i++) {
    $health = docker inspect --format "{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}" ai_study_assistant_mysql 2>$null
    if ($health -eq "healthy" -or (Test-TcpPort -Port $mysqlPort -and $health -eq "running")) {
        $mysqlReady = $true
        break
    }
    Start-Sleep -Seconds 2
    Write-Host "." -NoNewline
}
Write-Host ""
if (-not $mysqlReady) {
    throw "MySQL chua san sang sau 120 giay. Kiem tra bang lenh: docker compose logs mysql"
}
Write-Host "MySQL da san sang!" -ForegroundColor Green

# 3. Khoi dong Backend JAR
Write-Step "3/4 - Khoi dong Backend (http://localhost:8080)"
if (Test-TcpPort -Port 8080) {
    Write-Host "Cong 8080 dang hoat dong -> bo qua buoc khoi dong lai Backend." -ForegroundColor Yellow
}
else {
    if (-not (Get-Command java -ErrorAction SilentlyContinue)) {
        throw "Khong tim thay lenh 'java'. Hay cai JDK 17+ va them vao PATH."
    }

    $backendDir = Join-Path $RepoRoot "backend"
    $jarPath = Join-Path $backendDir "target\ai-study-assistant-backend-1.0.0.jar"
    if (-not (Test-Path $jarPath)) {
        $candidate = Get-ChildItem -Path (Join-Path $backendDir "target") -Filter "*.jar" -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -notlike "*.original" } |
            Sort-Object LastWriteTime -Descending |
            Select-Object -First 1
        if ($candidate) {
            $jarPath = $candidate.FullName
        }
        else {
            throw "Khong tim thay file JAR Backend. Hay build truoc bang lenh: cd backend; .\mvnw.cmd package -DskipTests"
        }
    }

    Write-Host "Khoi chay JAR: $jarPath"
    Start-Process -FilePath "java" `
        -ArgumentList @("-jar", "`"$jarPath`"") `
        -WorkingDirectory $backendDir `
        -WindowStyle Normal

    Write-Host "Dang cho Backend khoi dong (cong 8080)..." -NoNewline
    $backendReady = $false
    for ($i = 0; $i -lt 90; $i++) {
        if (Test-TcpPort -Port 8080) {
            $backendReady = $true
            break
        }
        Start-Sleep -Seconds 2
        Write-Host "." -NoNewline
    }
    Write-Host ""
    if (-not $backendReady) {
        throw "Backend chua mo cong 8080 sau 180 giay. Hay kiem tra cua so console cua Backend de xem loi."
    }
    Write-Host "Backend da san sang tai http://localhost:8080 !" -ForegroundColor Green
}

# 4. Mo ung dung Desktop da cai dat
Write-Step "4/4 - Mo ung dung Desktop AI Study Assistant"
$possibleExes = @(
    (Join-Path $env:LOCALAPPDATA "Programs\ai-study-assistant-desktop\AI Study Assistant.exe"),
    (Join-Path $env:LOCALAPPDATA "Programs\AI Study Assistant\AI Study Assistant.exe"),
    (Join-Path $RepoRoot "desktop\release\win-unpacked\AI Study Assistant.exe")
)

$appExe = $possibleExes | Where-Object { Test-Path $_ } | Select-Object -First 1
if ($appExe) {
    Write-Host "Dang mo: $appExe" -ForegroundColor Green
    Start-Process -FilePath $appExe
}
else {
    $setupExe = Join-Path $RepoRoot "desktop\release\AI Study Assistant-Setup-1.0.0.exe"
    Write-Warning "Chua tim thay ban cai dat Desktop. Hay chay bo cai: $setupExe"
}

Write-Host "`nHoan tat! Swagger UI: http://localhost:8080/swagger-ui.html" -ForegroundColor Green
