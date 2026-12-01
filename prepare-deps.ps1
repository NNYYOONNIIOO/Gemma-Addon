param(
    [Parameter(Mandatory=$true)] [string] $ModsDirectory,
    [string] $GemmaApiJar,
    [string] $MappingsDirectory
)
$ErrorActionPreference = 'Stop'
$names = @(
    'Gemma-1.12.2-2.0.0.jar',
    'Botaniverse 1.1-1.jar', 'botania-r1.10-377.jar', 'Thaumcraft-1.12.2-6.1.BETA26.jar',
    'mythicbotany_legacy-1.0.6.jar', 'ae2-uel-v0.56.7.jar',
    'environmentaltech-1.12.2-2.1.0.0.jar', 'valkyrielib-1.12.2-2.1.0.0.jar',
    'FluxNetworks-1.12.2-4.1.1.34.jar'
)
$mods = (Resolve-Path -LiteralPath $ModsDirectory).Path
$sources = $names | ForEach-Object { (Resolve-Path -LiteralPath (Join-Path $mods $_)).Path }
$destination = Join-Path $PSScriptRoot 'libs'
New-Item -ItemType Directory -Force -Path $destination | Out-Null
if ($GemmaApiJar) {
    Copy-Item -LiteralPath (Resolve-Path -LiteralPath $GemmaApiJar).Path -Destination (Join-Path $destination 'Gemma-1.12.2-2.0.0-api.jar')
}
foreach ($source in $sources) { Copy-Item -LiteralPath $source -Destination $destination }
if ($MappingsDirectory) {
    $mappingDestination = Join-Path $PSScriptRoot 'gradle-local-repo\net\minecraft\mappings_stable\39-1.12'
    $mappings = foreach ($ext in 'pom','zip') {
        (Resolve-Path -LiteralPath (Join-Path $MappingsDirectory "mappings_stable-39-1.12.$ext")).Path
    }
    New-Item -ItemType Directory -Force -Path $mappingDestination | Out-Null
    foreach ($mapping in $mappings) { Copy-Item -LiteralPath $mapping -Destination $mappingDestination }
}
Write-Output "Prepared local build dependencies in $destination"
