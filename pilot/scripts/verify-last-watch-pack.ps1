#requires -Version 7.2
<#
Run against the final generated player ZIP, not an input overlay. Read only.
Fail closed if seasonal cleanup, remapping or a mixer change removes the original cue.
#>
[CmdletBinding()]
param([Parameter(Mandatory)][string] $Pack)

$ErrorActionPreference = 'Stop'
$namespace = 'enthusia_last_watch'
$event = 'challenge.last_watch'
$reference = '42e9ce10128aa17bcd22d471c06bcd2c513fb1513c350c74799e244c2e951733'

function Find-Entry([System.IO.Compression.ZipArchive] $Archive, [string] $Key) {
    $entries = @($Archive.Entries | Where-Object { $_.FullName -ceq $Key })
    if ($entries.Count -ne 1) { throw "Expected exactly one $Key; found $($entries.Count)" }
    return $entries[0]
}

function Find-Property([System.Text.Json.JsonElement] $Element, [string] $Key) {
    $props = @($Element.EnumerateObject() | Where-Object { $_.Name -ceq $Key })
    if ($props.Count -ne 1) { throw "Missing or ambiguous sound property: $Key" }
    return $props[0].Value
}

$resolved = (Resolve-Path -LiteralPath $Pack).ProviderPath
$archive = [System.IO.Compression.ZipFile]::OpenRead($resolved)
try {
    $manifest = Find-Entry $archive "assets/$namespace/sounds.json"
    if ($manifest.Length -gt 1048576) { throw 'Unexpected sound manifest size' }
    $stream = $manifest.Open()
    try { $json = [System.Text.Json.JsonDocument]::Parse($stream) }
    finally { $stream.Dispose() }
    try {
        $definition = Find-Property $json.RootElement $event
        $sounds = Find-Property $definition 'sounds'
        if ($sounds.GetArrayLength() -ne 1) { throw 'Expected exactly one sound, not a random pool' }
        $sound = $sounds[0]
        if ($sound.ValueKind -eq 'Object') {
            foreach ($item in $sound.EnumerateObject()) {
                switch -CaseSensitive ($item.Name) {
                    'name' { }
                    'stream' { if ($item.Value.GetBoolean()) { throw 'Unexpected streamed cue' } }
                    'volume' { if ($item.Value.GetDouble() -ne 1) { throw 'Volume changed' } }
                    'pitch' { if ($item.Value.GetDouble() -ne 1) { throw 'Pitch changed' } }
                    'type' { if ($item.Value.GetString() -cne 'file') { throw 'Cue must be a file' } }
                    default { throw "Unexpected mix property: $($item.Name)" }
                }
            }
            $sound = Find-Property $sound 'name'
        }
        $name = $sound.GetString()
        if ($name -cnotmatch '^enthusia_last_watch:([a-z0-9_/-]+)$') { throw 'Unexpected cue namespace or path' }
        $asset = Find-Entry $archive "assets/$namespace/sounds/$($Matches[1]).ogg"
    } finally { $json.Dispose() }
    if ($asset.Length -ne 71105) { throw 'Wrong Last Watch clip size' }
    $stream = $asset.Open()
    try { $digest = [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($stream)).ToLowerInvariant() }
    finally { $stream.Dispose() }
    if ($digest -cne $reference) { throw 'The OGG is not the original Last Watch clip' }
    Write-Output "PASS  ${namespace}:$event -> $($asset.FullName)  SHA256=$digest"
} finally { $archive.Dispose() }
