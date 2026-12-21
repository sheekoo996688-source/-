Horizon ERP - Windows Desktop App
=================================

طريقة التشغيل على Windows:

1. حمّل الملفات الثلاثة دي (horizon_part_aa, horizon_part_ab, horizon_part_ac)
   وحطهم في نفس المجلد.

2. افتح Command Prompt أو PowerShell في المجلد ده ونفّذ:

   Windows CMD:
   copy /b horizon_part_aa + horizon_part_ab + horizon_part_ac Horizon-ERP-Windows.zip

   Windows PowerShell:
   cat horizon_part_aa, horizon_part_ab, horizon_part_ac -Destination Horizon-ERP-Windows.zip

   أو على Mac/Linux:
   cat horizon_part_aa horizon_part_ab horizon_part_ac > Horizon-ERP-Windows.zip

3. فك الضغط عن الملف:
   - كليك يمين على Horizon-ERP-Windows.zip → Extract All

4. افتح مجلد win-unpacked ودبل كليك على "Horizon ERP.exe"

المتطلبات:
- Windows 10/11 (64-bit)
- مش محتاج تثبيت أي حاجة تانية، كل الملفات موجودة جوه المجلد

للبناء من المصدر (للمطورين):
1. ثبّت Node.js من nodejs.org
2. افتح terminal في مجلد electron-app
3. نفّذ:
   npm install
   npm run dist
4. هتلاقي الـ installer في مجلد dist/
