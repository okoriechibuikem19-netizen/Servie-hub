# Backs up the Service Hub MongoDB database to backups\servicehub-<date>.archive.gz
#
#   .\scripts\backup.ps1                      # local Docker container (servicehub-mongo)
#   .\scripts\backup.ps1 -Database servicehub -Container servicehub-mongo
#
# Uses mongodump inside the MongoDB container (the mongo:8 image includes it),
# so nothing extra needs installing on Windows. The archive is copied out with
# "docker cp" (PowerShell's ">" would corrupt binary data).
# Uploaded work photos live on disk (UPLOAD_DIR, default backend\data\uploads):
# back that folder up as well. Keep backups off this computer (e.g. cloud storage),
# encrypted, and test a restore regularly with restore-drill.ps1.
param(
  [string]$Database = "servicehub",
  [string]$Container = "servicehub-mongo",
  [string]$OutDir = (Join-Path $PSScriptRoot "..\backups")
)
$ErrorActionPreference = "Stop"

$stamp = Get-Date -Format "yyyy-MM-dd_HHmmss"
$name = "$Database-$stamp.archive.gz"
New-Item -ItemType Directory -Force $OutDir | Out-Null

docker exec $Container mongodump --db $Database --gzip --archive=/tmp/$name
if ($LASTEXITCODE -ne 0) { throw "mongodump failed (is Docker running and the container up?)" }
docker cp "${Container}:/tmp/$name" (Join-Path $OutDir $name)
if ($LASTEXITCODE -ne 0) { throw "docker cp failed" }
docker exec $Container rm -f /tmp/$name | Out-Null

$file = Get-Item (Join-Path $OutDir $name)
Write-Host "Backup written: $($file.FullName) ($([math]::Round($file.Length / 1KB)) KB)"
Write-Host "Now check it can be restored:  .\scripts\restore-drill.ps1 -Archive `"$($file.FullName)`""
