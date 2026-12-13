# SPDX-License-Identifier: MIT
# Copyright (c) 2026 Vincent Vonk

function Assert-UiTestPlugin {
    param([string]$Plugins, [string]$Jar, [string]$Version)

    $files = @(Get-ChildItem -LiteralPath $Plugins -File -Force -Filter '*.jar')
    if ($files.Count -ne 1 -or $files[0].Name -cne "soapui-system-theme-$Version.jar") {
        throw 'Expected exactly one current System Theme JAR in the isolated desktop profile.'
    }
    $copy = $files[0].FullName
    if ((Get-FileHash -LiteralPath $copy -Algorithm SHA256).Hash -ne (Get-FileHash -LiteralPath $Jar -Algorithm SHA256).Hash) {
        throw 'Desktop profile JAR differs from the built JAR.'
    }
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $archive = [IO.Compression.ZipFile]::OpenRead($copy)
    try {
        $entry = $archive.GetEntry('META-INF/soapui-system-theme.version')
        if (-not $entry -or -not $archive.GetEntry('soapui/systemtheme/SystemThemePlugin.class')) {
            throw 'Desktop profile JAR lacks its version or entry point.'
        }
        $reader = New-Object IO.StreamReader($entry.Open())
        try { $actual = $reader.ReadToEnd().Trim() } finally { $reader.Dispose() }
        if ($actual -cne $Version) { throw 'Desktop profile JAR has an incorrect embedded version.' }
    } finally { $archive.Dispose() }
}

function New-UiTestProfile {
    param([string]$BuildRoot, [string]$Jar, [string]$Version)

    $profilePath = Join-Path $BuildRoot ('ui-home-' + [guid]::NewGuid().ToString('N'))
    $plugins = Join-Path $profilePath '.soapuios\plugins'
    New-Item -ItemType Directory -Path $plugins | Out-Null
    Copy-Item -LiteralPath $Jar -Destination $plugins
    'mode=LIGHT' | Set-Content -LiteralPath (Join-Path $profilePath '.soapuios\system-theme.properties') -Encoding ASCII
    Assert-UiTestPlugin -Plugins $plugins -Jar $Jar -Version $Version
    return $profilePath
}
