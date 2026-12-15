# Minimal Blockbench MCP client (Blockbench must be open with the MCP plugin; default http://localhost:3000/bb-mcp).
# Usage:  . .\bb-mcp.ps1 ; Invoke-BB 'tools/list' @{} ; Invoke-BBTool 'tool_name' @{ arg = 1 }
$script:BBUrl = 'http://localhost:3000/bb-mcp'
$script:BBSession = $null
$script:BBId = 1

function Initialize-BB {
    $body = @{ jsonrpc = '2.0'; id = $script:BBId++; method = 'initialize'; params = @{ protocolVersion = '2025-03-26'; capabilities = @{}; clientInfo = @{ name = 'iaf-remaster'; version = '1' } } } | ConvertTo-Json -Depth 20 -Compress
    $r = Invoke-WebRequest -Uri $script:BBUrl -Method Post -Body $body -ContentType 'application/json' -Headers @{ Accept = 'application/json, text/event-stream' } -UseBasicParsing -TimeoutSec 30
    $script:BBSession = $r.Headers['mcp-session-id']
    $note = @{ jsonrpc = '2.0'; method = 'notifications/initialized' } | ConvertTo-Json -Compress
    Invoke-WebRequest -Uri $script:BBUrl -Method Post -Body $note -ContentType 'application/json' -Headers @{ Accept = 'application/json, text/event-stream'; 'mcp-session-id' = $script:BBSession } -UseBasicParsing -TimeoutSec 30 | Out-Null
}

function Invoke-BB([string]$Method, $Params) {
    if (-not $script:BBSession) { Initialize-BB }
    $body = @{ jsonrpc = '2.0'; id = $script:BBId++; method = $Method; params = $Params } | ConvertTo-Json -Depth 40 -Compress
    $bytes = [Text.Encoding]::UTF8.GetBytes($body)
    $r = Invoke-WebRequest -Uri $script:BBUrl -Method Post -Body $bytes -ContentType 'application/json; charset=utf-8' -Headers @{ Accept = 'application/json, text/event-stream'; 'mcp-session-id' = $script:BBSession } -UseBasicParsing -TimeoutSec 300
    $text = [Text.Encoding]::UTF8.GetString($r.RawContentStream.ToArray())
    if ($text -match '^\s*event:|^\s*data:') { $text = ($text -split "`n" | Where-Object { $_ -like 'data:*' } | ForEach-Object { $_.Substring(5).Trim() }) -join '' }
    return $text | ConvertFrom-Json
}

function Invoke-BBTool([string]$Name, $Arguments) {
    return Invoke-BB 'tools/call' @{ name = $Name; arguments = $Arguments }
}
