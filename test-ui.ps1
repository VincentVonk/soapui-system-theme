# SPDX-License-Identifier: MIT
# Copyright (c) 2026 Vincent Vonk

param([Parameter(Mandatory=$true)][string]$SoapUiHome)
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'scripts\SoapUiInstallation.ps1')
$soapUi = Resolve-SoapUiInstallation -SoapUiHome $SoapUiHome
$SoapUiHome = $soapUi.Home
$pluginSource = Get-Content -LiteralPath (Join-Path $PSScriptRoot 'src/main/java/soapui/systemtheme/SystemThemePlugin.java') -Raw
$versionMatch = [regex]::Match($pluginSource, '\bVERSION\s*=\s*"(\d+\.\d+\.\d+)"')
if (-not $versionMatch.Success) { throw 'Cannot read the central plugin VERSION.' }
$version = $versionMatch.Groups[1].Value
$base = $PSScriptRoot
. (Join-Path $base 'scripts\UiTestProfile.ps1')
$jar = Join-Path $base "dist\soapui-system-theme-$version.jar"
$uiHome = New-UiTestProfile -BuildRoot (Join-Path $base 'build') -Jar $jar -Version $version
Write-Host "Verified desktop profile for System Theme $version at $uiHome"
$cp = $soapUi.Jar + ';' + (Join-Path $SoapUiHome 'lib\*')
$nativeOptions = @()
if (Test-Path -LiteralPath (Join-Path $base 'build\native-titlebar\supported')) { $nativeOptions = @('-Dsoapui.theme.testNativeTitleBar=true') }
& (Join-Path $SoapUiHome 'jre\bin\java.exe') '-Djava.awt.headless=false' @nativeOptions "-Dsoapui.theme.expectedHostVersion=$($soapUi.Version)" "-Duser.home=$uiHome" "-Djava.io.tmpdir=$(Join-Path $base 'build\tmp')" "-Dsoapui.home=$(Join-Path $SoapUiHome 'bin')" --add-opens=java.desktop/javax.swing=ALL-UNNAMED --add-opens=java.base/java.lang=ALL-UNNAMED --add-opens=java.desktop/java.beans=ALL-UNNAMED -cp "$(Join-Path $base 'build\test-classes');$cp" soapui.systemtheme.FullUiTests (Join-Path $base 'build\full-ui')
if ($LASTEXITCODE -ne 0) { throw 'Full SoapUI desktop integration test failed.' }
