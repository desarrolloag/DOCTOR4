[Console]::OutputEncoding = [System.Text.UTF8Encoding]::UTF8

$downloads = "$env:USERPROFILE\Downloads"
$archivo1 = Get-ChildItem "$downloads\Cat*.xlsx" | Select-Object -First 1
$archivo2 = Get-ChildItem "$downloads\Land*.xlsx" | Select-Object -First 1

$files = @()
if ($archivo1) { $files += $archivo1.FullName }
if ($archivo2) { $files += $archivo2.FullName }

if ($files.Count -eq 0) {
    Write-Host "[ERROR] No se encontraron archivos Excel en $downloads"
    exit 1
}

$outputCsv = Join-Path $PSScriptRoot "..\catalog_unified.csv"
if (Test-Path $outputCsv) { Remove-Item $outputCsv -Force }

$xl = New-Object -ComObject Excel.Application
$xl.Visible = $false
$xl.DisplayAlerts = $false

$allRows = @()

function Get-CellValue {
    param($ws, $row, $col)
    if ($col -lt 1 -or $col -gt $ws.UsedRange.Columns.Count) { return $null }
    try {
        $v = $ws.Cells.Item($row, $col).Value2
        if ($null -eq $v -or $v -is [System.DBNull]) { return $null }
        return $v.ToString()
    } catch {
        return $null
    }
}

function Remove-Accents {
    param($text)
    if (-not $text) { return $text }
    $text = $text.ToLower()
    $text = $text -replace "á", "a" -replace "é", "e" -replace "í", "i" -replace "ó", "o" -replace "ú", "u"
    $text = $text -replace "ñ", "n" -replace "ü", "u"
    return $text
}

foreach ($file in $files) {
    if (-not (Test-Path $file)) {
        Write-Host "[ADVERTENCIA] No se encontró: $file"
        continue
    }
    Write-Host "[INFO] Leyendo $file ..."
    $wb = $null
    try {
        $wb = $xl.Workbooks.Open($file)
    } catch {
        Write-Host "[ERROR] No se pudo abrir: $file"
        continue
    }

    foreach ($ws in $wb.Worksheets) {
        $wsName = $ws.Name
        $rowsCount = $ws.UsedRange.Rows.Count
        $maxCols = $ws.UsedRange.Columns.Count
        
        # Buscar fila de encabezados: cualquier fila en las primeras 15 que tenga al menos 2 celdas con "parte" o "nivel" o "categoria"
        $headerIdx = 0
        for ($r = 1; $r -le [math]::Min(15, $rowsCount); $r++) {
            $rowText = ""
            for ($c = 1; $c -le $maxCols; $c++) {
                $v = Get-CellValue $ws $r $c
                if ($v) { $rowText += " " + (Remove-Accents $v) }
            }
            $rt = Remove-Accents $rowText
            $kwCount = 0
            foreach ($kw in @("parte", "nivel", "categoria", "tag")) {
                if ($rt -like "*$kw*") { $kwCount++ }
            }
            if ($kwCount -ge 2) { $headerIdx = $r; break }
        }
        
        if ($headerIdx -eq 0) { 
            Write-Host "[ADVERTENCIA] Hoja '$wsName': no se detectaron encabezados"
            continue 
        }
        
        # Leer encabezados
        $headers = @()
        for ($c = 1; $c -le $maxCols; $c++) {
            $v = Get-CellValue $ws $headerIdx $c
            $headers += if ($v) { $v } else { "col_$c" }
        }
        
        # Buscar columna de parte: cualquier encabezado que contenga "parte" (sin acentos)
        $idxParte = -1
        for ($c = 0; $c -le $headers.Count - 1; $c++) {
            $h = Remove-Accents $headers[$c]
            if ($h -like "*parte*") {
                $idxParte = $c
                break
            }
        }
        
        if ($idxParte -lt 0) {
            Write-Host "[ADVERTENCIA] Hoja '$wsName': no se encontró columna de parte (encabezados: $($headers -join ', '))"
            continue
        }
        
        $colParte = $idxParte + 1
        Write-Host "  Hoja '$wsName': columna de parte = $colParte ($($headers[$idxParte]))"
        
        # Otras columnas opcionales
        $idxDesc = -1; $idxTags = -1; $idxUrl = -1
        $idxNiveles = @()
        for ($c = 0; $c -le $headers.Count - 1; $c++) {
            $h = Remove-Accents $headers[$c]
            if ($h -like "*descripcion*" -or $h -like "*descripcion*") { $idxDesc = $c }
            if ($h -like "*tag*") { $idxTags = $c }
            if ($h -like "*enlace*") { $idxUrl = $c }
            if ($h -like "nivel*" -or $h -like "categoria*") {
                $idxNiveles += $c
            }
        }
        
        $colDesc = if ($idxDesc -ge 0) { $idxDesc + 1 } else { 0 }
        $colTags = if ($idxTags -ge 0) { $idxTags + 1 } else { 0 }
        $colUrl  = if ($idxUrl -ge 0) { $idxUrl + 1 } else { 0 }
        $colNiveles = $idxNiveles | ForEach-Object { $_ + 1 }
        
        $hojaCount = 0
        for ($r = $headerIdx + 1; $r -le $rowsCount; $r++) {
            $parteRaw = Get-CellValue $ws $r $colParte
            if (-not $parteRaw) { continue }
            $parte = $parteRaw.Trim()
            if ($parte -eq "") { continue }
            
            $desc = ""
            if ($colDesc -gt 0) {
                $v = Get-CellValue $ws $r $colDesc
                if ($v) { $desc = $v.Trim() }
            }
            if ($desc -eq "" -and $colNiveles.Count -gt 0) {
                $partesDesc = @()
                foreach ($cn in $colNiveles) {
                    $v = Get-CellValue $ws $r $cn
                    if ($v) { $partesDesc += $v.Trim() }
                }
                $desc = $partesDesc -join " > "
            }
            if ($desc -eq "") { $desc = $parte }
            
            $tags = ""
            if ($colTags -gt 0) {
                $v = Get-CellValue $ws $r $colTags
                if ($v) { $tags = $v.Trim() }
            }
            
            $url = ""
            if ($colUrl -gt 0) {
                $v = Get-CellValue $ws $r $colUrl
                if ($v) { $url = $v.Trim() }
            }
            
            $marca = ""
            if ($tags) { $m = $tags.Split(",")[0].Trim(); if ($m) { $marca = $m } }
            
            $categoria = ""
            $subcategoria = ""
            if ($colNiveles.Count -ge 1) {
                $v = Get-CellValue $ws $r $colNiveles[0]
                if ($v) { $categoria = $v.Trim() }
            }
            if ($colNiveles.Count -ge 2) {
                $v = Get-CellValue $ws $r $colNiveles[1]
                if ($v) { $subcategoria = $v.Trim() }
            }
            
            $fuente = Split-Path $file -Leaf
            
            $allRows += [pscustomobject]@{
                num_parte   = $parte
                parte       = $desc
                ces         = $desc
                categoria   = $categoria
                subcategoria= $subcategoria
                marca       = $marca
                tags        = $tags
                url_producto= $url
                fuente      = $fuente
            }
            $hojaCount++
        }
        Write-Host "  Hoja '$wsName': $hojaCount productos"
    }
    
    $wb.Close($false)
}

$xl.Quit()
[System.Runtime.Interopservices.Marshal]::ReleaseComObject($xl) | Out-Null

# Deduplicar
$seen = @{}
$uniqueRows = @()
foreach ($row in $allRows) {
    if (-not $seen.Contains($row.num_parte)) {
        $seen[$row.num_parte] = $true
        $uniqueRows += $row
    }
}

$uniqueRows | Export-Csv -Path $outputCsv -Encoding UTF8 -NoTypeInformation -Delimiter ","
Write-Host ""
Write-Host "[OK] CSV generado: $outputCsv"
Write-Host "[OK] Productos únicos totales: $($uniqueRows.Count)"
