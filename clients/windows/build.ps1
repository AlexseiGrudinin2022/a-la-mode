# Сборка автономного приложения Windows x64 и уведомлений поставщиков.
param(
    [int]$BuildNumber = 0,
    [string]$Output = "dist/windows"
)
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true
$project = Join-Path $PSScriptRoot 'ALaMode.csproj'
dotnet restore $project --locked-mode
dotnet publish $project -c Release -o $Output --no-restore -warnaserror "-p:ClientBuild=$BuildNumber"
if (!(Test-Path "$Output/ALaMode.exe")) { throw 'EXE not generated' }

# Читаем файлы из пакетов с теми же версиями, которые вошли в EXE.
$assets = Get-Content "$PSScriptRoot/obj/project.assets.json" -Raw | ConvertFrom-Json
$packages = $assets.packageFolders.PSObject.Properties.Name | Select-Object -First 1
$web = $assets.libraries.PSObject.Properties.Value.path | Where-Object { $_ -like "microsoft.web.webview2/*" }
$runtime = (Get-Content "$PSScriptRoot/bin/Release/net10.0-windows/win-x64/ALaMode.runtimeconfig.json" -Raw |
    ConvertFrom-Json).runtimeOptions.includedFrameworks
$net = ($runtime | Where-Object name -eq 'Microsoft.NETCore.App').version
$desktop = ($runtime | Where-Object name -eq 'Microsoft.WindowsDesktop.App').version
$notices = @(
    "$web/LICENSE.txt", "$web/NOTICE.txt",
    "microsoft.netcore.app.runtime.win-x64/$net/LICENSE.TXT",
    "microsoft.netcore.app.runtime.win-x64/$net/THIRD-PARTY-NOTICES.TXT",
    "microsoft.windowsdesktop.app.runtime.win-x64/$desktop/LICENSE"
)
$text = foreach ($item in $notices) {
    "===== $item ====="
    Get-Content -LiteralPath (Join-Path $packages $item) -Raw
}
$text | Set-Content -LiteralPath "$Output/Windows-Licenses.txt" -Encoding utf8
