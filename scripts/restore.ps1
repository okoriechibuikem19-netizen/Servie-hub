# Restores a backup OVER the live database. Destructive: everything since the
# backup is lost. Stop the backend first, and run restore-drill.ps1 before this.
#
#   .\scripts\restore.ps1 -Archive backups\servicehub-2026-12-04_090000.archive.gz
param(
  [Parameter(Mandatory = $true)][string]$Archive,
  [string]$Database = "servicehub",
  [string]$Container = "servicehub-mongo"
)
$ErrorActionPreference = "Stop"

Write-Host "This REPLACES the '$Database' database with $Archive." -ForegroundColor Yellow
$answer = Read-Host "Type the database name ($Database) to continue"
if ($answer -ne $Database) { Write-Host "Cancelled."; exit 1 }

$name = Split-Path $Archive -Leaf
docker cp $Archive "${Container}:/tmp/$name"
if ($LASTEXITCODE -ne 0) { throw "docker cp failed (is Docker running?)" }
docker exec $Container mongorestore --gzip --archive=/tmp/$name --drop --nsInclude "$Database.*"
if ($LASTEXITCODE -ne 0) { throw "mongorestore failed; the database may be partly restored. Restore again." }
docker exec $Container rm -f /tmp/$name | Out-Null
Write-Host "Restored. Start the backend again; migrations already applied are skipped."
