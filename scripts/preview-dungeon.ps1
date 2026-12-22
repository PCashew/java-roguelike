[CmdletBinding(DefaultParameterSetName='Preset')]
param(
    [Parameter(ParameterSetName='Preset')][string]$Preset = 'route-a',
    [Parameter(Mandatory,ParameterSetName='Files',Position=0)][string]$Stage1,
    [Parameter(Mandatory,ParameterSetName='Files',Position=1)][string]$Stage2,
    [Parameter(Mandatory,ParameterSetName='Files',Position=2)][string]$Stage3,
    [Parameter(ParameterSetName='Files',Position=3)]
    [Parameter(ParameterSetName='Preset')]
    [long]$Seed = 0
)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$tempRoot = [IO.Path]::GetFullPath([IO.Path]::GetTempPath())
$buildDir = Join-Path $tempRoot ('java-roguelike-dungeon-' + [Guid]::NewGuid().ToString('N'))
$null = New-Item -ItemType Directory -Path $buildDir
try {
    $sources = @(Get-ChildItem -LiteralPath (Join-Path $projectRoot 'src/main/java/com/roguelike/core/common') -Filter '*.java' | ForEach-Object FullName)
    $sources += Get-ChildItem -LiteralPath (Join-Path $projectRoot 'src/main/java/com/roguelike/core/dungeon') -Filter '*.java' | ForEach-Object FullName
    $sourcePath = (Join-Path $projectRoot 'src/main/java') + [IO.Path]::PathSeparator + (Join-Path $projectRoot 'src/d-contracts/java')
    & javac -sourcepath $sourcePath -encoding UTF-8 -Xlint:all -Werror -d $buildDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Dungeon compilation failed.' }
    $classes = $buildDir + [IO.Path]::PathSeparator + (Join-Path $projectRoot 'src/main/resources')
    if ($PSCmdlet.ParameterSetName -eq 'Files') {
        & java -cp $classes com.roguelike.core.dungeon.DungeonPreview $Stage1 $Stage2 $Stage3 $Seed
    } else {
        & java -cp $classes com.roguelike.core.dungeon.DungeonPreview $Preset $Seed
    }
    if ($LASTEXITCODE -ne 0) { throw 'Layout preview failed.' }
}
finally {
    $resolvedBuild = [IO.Path]::GetFullPath($buildDir)
    $tempPrefix = $tempRoot.TrimEnd([IO.Path]::DirectorySeparatorChar) + [IO.Path]::DirectorySeparatorChar
    if (-not $resolvedBuild.StartsWith($tempPrefix, [StringComparison]::OrdinalIgnoreCase) -or
        (Split-Path $resolvedBuild -Leaf) -notlike 'java-roguelike-dungeon-*') {
        throw 'Refusing to remove a build path outside the temporary directory.'
    }
    Remove-Item -LiteralPath $resolvedBuild -Recurse -Force
}
