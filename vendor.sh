#!/bin/bash
set -e
N=$(npm root)
cp "$N"/pptxgenjs/dist/pptxgen.bundle.js assets/ppt.js
cp "$N"/exceljs/dist/exceljs.min.js assets/excel.js
cp "$N"/docx/dist/index.iife.js assets/doc.js
cp "$N"/fflate/umd/index.js assets/zip.js
cp "$N"/pdfjs-dist/build/pdf.min.mjs assets/pdf.mjs
cp "$N"/pdfjs-dist/build/pdf.worker.min.mjs assets/worker.mjs
