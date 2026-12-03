# Proves a backup can actually be restored, WITHOUT touching the live database.
#
#   .\scripts\restore-drill.ps1 -Archive backups\servicehub-2026-12-04_090000.archive.gz
#
# It restores the archive into a separate database (servicehub_restore_check),
# compares the number of documents in every collection with the live one, prints
# a table, and deletes the check database again. A backup you have never
# restored is only a hope; run this after every backup you plan to rely on.
param(
  [Parameter(Mandatory = $true)][string]$Archive,
  [string]$Database = "servicehub",
  [string]$Container = "servicehub-mongo"
)
$ErrorActionPreference = "Stop"
$check = "${Database}_restore_check"
$name = Split-Path $Archive -Leaf

docker cp $Archive "${Container}:/tmp/$name"
if ($LASTEXITCODE -ne 0) { throw "docker cp failed (is Docker running?)" }

# --nsFrom/--nsTo restore every collection under the check database's name.
docker exec $Container mongorestore --gzip --archive=/tmp/$name --drop --nsFrom "$Database.*" --nsTo "$check.*"
if ($LASTEXITCODE -ne 0) { throw "mongorestore failed: this backup can NOT be restored" }

$script = @"
const live = db.getSiblingDB('$Database'), copy = db.getSiblingDB('$check');
let ok = true;
const names = copy.getCollectionNames().sort();
for (const n of names) {
  const a = live.getCollection(n).countDocuments(), b = copy.getCollection(n).countDocuments();
  const idx = copy.getCollection(n).getIndexes().length;
  print(n.padEnd(28) + String(b).padStart(8) + ' restored   ' + String(a).padStart(8) + ' live now   ' + idx + ' indexes');
  if (b === 0 && a > 0) ok = false;
}
if (names.length === 0) ok = false;
print(ok ? 'RESTORE DRILL PASSED' : 'RESTORE DRILL FAILED: empty or missing collections');
copy.dropDatabase();
"@
docker exec $Container mongosh --quiet --eval $script
docker exec $Container rm -f /tmp/$name | Out-Null
Write-Host "(Counts can differ from live if people used the app after the backup.)"
