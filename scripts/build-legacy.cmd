@echo off
setlocal
if "%~2"=="" exit /b 2
py -3 "%~dp0..\adapter\patch_legacy.py" "%~f1" "%~f2" || exit /b 1
cd /d "%~f2" || exit /b 1
if not defined VSCMD_VER call "%ProgramFiles(x86)%\Microsoft Visual Studio\2022\BuildTools\VC\Auxiliary\Build\vcvars64.bat"
if errorlevel 1 exit /b 1
mkdir build
lib /nologo /machine:x64 /def:sdk\vicehook\ViceHook.def /out:build\ViceHook.lib || exit /b 1
cl /nologo /std:c++17 /O2 /EHsc /MT /LD /utf-8 /W3 /D_CRT_SECURE_NO_WARNINGS /Isdk\vicehook\inc /Isrc /Fobuild\ src\*.cpp /link /LIBPATH:build ViceHook.lib user32.lib gdi32.lib /OUT:build\Kerosene.asi /DYNAMICBASE /NXCOMPAT
exit /b %errorlevel%
