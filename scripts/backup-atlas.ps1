# Backs up the Atlas database to backups\atlas-servicehub-<date>.archive.gz
#
#   $env:ATLAS_URI = "mongodb+srv://servicehub-backup:...@..."   # the BACKUP user; this window only, never in a file
#   .\scripts\backup-atlas.ps1
#
# Needs the MongoDB Database Tools (mongodump/mongorestore) on Windows:
#   winget install MongoDB.DatabaseTools     (then open a new PowerShell window)
# and this computer's IP allowed in Atlas → Network Access.
#
# The archive holds personal data (names, phones, addresses, messages): keep it
# off shared folders, encrypted (e.g. a password-protected 7-Zip archive or an
# encrypted drive), and delete old ones. Photos are in Cloudinary, not in this backup.
param(
  [string]$Database = "servicehub",
  [string]$OutDir = (Join-Path $PSScriptRoot "..\backups")
)
$ErrorActionPreference = "Stop"
if (-not $env:ATLAS_URI) { throw "Set `$env:ATLAS_URI to the Atlas connection string first (in this PowerShell window only)." }
if (-not (Get-Command mongodump -ErrorAction SilentlyContinue)) { throw "mongodump not found. Run: winget install MongoDB.DatabaseTools, then open a new window." }

$stamp = Get-Date -Format "yyyy-MM-dd_HHmmss"
New-Item -ItemType Directory -Force $OutDir | Out-Null
$file = Join-Path (Resolve-Path $OutDir) "atlas-$Database-$stamp.archive.gz"

# Login sessions and rate-limit counters are short-lived; no need to keep them.
mongodump --uri="$env:ATLAS_URI" --db=$Database --gzip --archive="$file" `
  --excludeCollection=sessions --excludeCollection=rate_limits
if ($LASTEXITCODE -ne 0) { throw "mongodump failed (wrong URI/password, or this IP not allowed in Atlas Network Access?)" }

$size = [math]::Round((Get-Item $file).Length / 1KB)
Write-Host "Backup written: $file ($size KB)"
Write-Host "Check it restores (into a separate test database):  .\scripts\restore-atlas.ps1 -Archive `"$file`" -Drill"
