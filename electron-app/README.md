# Horizon ERP - Electron Desktop App

تطبيق سطح مكتب Windows مبني بـ Electron.

## الملفات
- `Horizon_ERP.html` - ملف التطبيق الرئيسي (v213)
- `main.js` - Electron main process
- `package.json` - إعدادات البناء

## البناء محليًا على Windows

### المتطلبات
- Node.js (LTS) من https://nodejs.org

### خطوات البناء
```bash
# 1. ثبّت الـ dependencies
npm install

# 2. ابنِ الـ installer (.exe)
npm run dist
```

الـ installer هتلاقي في مجلد `dist/` باسم `Horizon ERP Setup 1.0.0.exe`.

## التشغيل في وضع التطوير
```bash
npm start
```
