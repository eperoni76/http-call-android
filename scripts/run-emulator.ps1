param(
    [string]$AvdName = "",
    [switch]$SkipBuild,
    [switch]$RunTests,
    [switch]$Logcat,
    [int]$BootTimeoutSeconds = 180
)

$ErrorActionPreference = "Stop"

$ProjectRoot = Split-Path -Parent $PSScriptRoot
$PackageName = "com.httpcall.lights"
$MainActivity = "$PackageName/.MainActivity"

function Resolve-AndroidSdk {
    if ($env:ANDROID_HOME -and (Test-Path $env:ANDROID_HOME)) {
        return $env:ANDROID_HOME
    }
    if ($env:ANDROID_SDK_ROOT -and (Test-Path $env:ANDROID_SDK_ROOT)) {
        return $env:ANDROID_SDK_ROOT
    }
    $localProps = Join-Path $ProjectRoot "local.properties"
    if (Test-Path $localProps) {
        $sdkLine = Get-Content $localProps | Where-Object { $_ -match '^sdk\.dir=' } | Select-Object -First 1
        if ($sdkLine) {
            $rawPath = ($sdkLine -replace '^sdk\.dir=', '').Trim()
            $unescaped = $rawPath -replace '\\\\', '\' -replace '\\:', ':'
            if (Test-Path $unescaped) {
                return $unescaped
            }
        }
    }
    $defaultSdk = Join-Path $env:LOCALAPPDATA "Android\Sdk"
    if (Test-Path $defaultSdk) {
        return $defaultSdk
    }
    throw "Android SDK non trovato. Imposta ANDROID_HOME oppure sdk.dir in local.properties."
}

function Get-OnlineDevices {
    param([string]$AdbExe)
    $lines = & $AdbExe devices 2>$null | Select-Object -Skip 1
    $online = @()
    foreach ($line in $lines) {
        if ($line -match '^(\S+)\s+device\s*$') {
            $online += $Matches[1]
        }
    }
    return $online
}

$SdkDir = Resolve-AndroidSdk
$AdbExe = Join-Path $SdkDir "platform-tools\adb.exe"
$EmulatorExe = Join-Path $SdkDir "emulator\emulator.exe"

if (-not (Test-Path $AdbExe)) {
    throw "adb.exe non trovato in: $AdbExe"
}
if (-not (Test-Path $EmulatorExe)) {
    throw "emulator.exe non trovato in: $EmulatorExe"
}

Write-Host "==> Android SDK: $SdkDir" -ForegroundColor Cyan

# Assicura che il server adb sia attivo
& $AdbExe start-server | Out-Null

$devices = @(Get-OnlineDevices -AdbExe $AdbExe)
$targetSerial = $null

if ($devices.Count -gt 0) {
    # Preferisci un emulatore gia' avviato se presente, altrimenti il primo device online
    $emulatorDevice = $devices | Where-Object { $_ -like "emulator-*" } | Select-Object -First 1
    $targetSerial = if ($emulatorDevice) { $emulatorDevice } else { $devices[0] }
    Write-Host "==> Dispositivo gia' attivo: $targetSerial" -ForegroundColor Green
} else {
    $avds = @(& $EmulatorExe -list-avds | Where-Object { -not [string]::IsNullOrWhiteSpace($_) })
    if ($avds.Count -eq 0) {
        throw "Nessun emulatore (AVD) trovato. Creane uno in Android Studio o con Android Device Hub."
    }

    if ([string]::IsNullOrWhiteSpace($AvdName)) {
        $AvdName = $avds[0].Trim()
    } elseif ($avds -notcontains $AvdName) {
        throw "AVD '$AvdName' non trovato. AVD disponibili: $($avds -join ', ')"
    }

    Write-Host "==> Avvio emulatore '$AvdName'..." -ForegroundColor Cyan
    Start-Process -FilePath $EmulatorExe -ArgumentList @("-avd", $AvdName, "-no-boot-anim") -WindowStyle Normal

    Write-Host "==> Attesa avvio completo dell'emulatore (timeout ${BootTimeoutSeconds}s)..." -ForegroundColor Yellow
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    $booted = $false

    while ($sw.Elapsed.TotalSeconds -lt $BootTimeoutSeconds) {
        Start-Sleep -Seconds 2
        $currentDevices = @(Get-OnlineDevices -AdbExe $AdbExe)
        $emu = $currentDevices | Where-Object { $_ -like "emulator-*" } | Select-Object -First 1
        if ($emu) {
            $targetSerial = $emu
            $bootCompleted = (& $AdbExe -s $targetSerial shell getprop sys.boot_completed 2>$null | Out-String).Trim()
            if ($bootCompleted -eq "1") {
                $booted = $true
                break
            }
        }
    }

    if (-not $booted) {
        throw "Timeout durante l'avvio dell'emulatore '$AvdName'."
    }

    Write-Host "==> Emulatore pronto: $targetSerial" -ForegroundColor Green
}

if (-not $SkipBuild) {
    Push-Location $ProjectRoot
    try {
        $gradleTasks = @()
        if ($RunTests) {
            $gradleTasks += "testDebugUnitTest"
        }
        $gradleTasks += "installDebug"

        Write-Host "==> Esecuzione Gradle: .\\gradlew.bat $($gradleTasks -join ' ')" -ForegroundColor Cyan
        $env:ANDROID_SERIAL = $targetSerial
        & (Join-Path $ProjectRoot "gradlew.bat") @gradleTasks
        if ($LASTEXITCODE -ne 0) {
            throw "Build/installazione Gradle fallita (exit code $LASTEXITCODE)."
        }
    } finally {
        Pop-Location
    }
}

Write-Host "==> Avvio app $MainActivity su $targetSerial..." -ForegroundColor Cyan
& $AdbExe -s $targetSerial shell am start -n $MainActivity | Out-Null
Write-Host "==> App avviata su $targetSerial!" -ForegroundColor Green

if ($Logcat) {
    Start-Sleep -Seconds 1
    $appPid = (& $AdbExe -s $targetSerial shell pidof -s $PackageName 2>$null | Out-String).Trim()
    if ($appPid) {
        Write-Host "==> Logcat per $PackageName (PID $appPid) - Ctrl+C per uscire" -ForegroundColor Cyan
        & $AdbExe -s $targetSerial logcat --pid=$appPid
    } else {
        Write-Host "==> Logcat filtrato per $PackageName - Ctrl+C per uscire" -ForegroundColor Cyan
        & $AdbExe -s $targetSerial logcat "*:S" "HttpCallLights:V" "AndroidRuntime:E"
    }
}
