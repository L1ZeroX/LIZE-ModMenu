@echo off
setlocal
cd /d "%~dp0.."
if not defined VSCMD_VER call "%ProgramFiles(x86)%\Microsoft Visual Studio\2022\BuildTools\VC\Auxiliary\Build\vcvars64.bat"
if errorlevel 1 exit /b 1
if not exist out mkdir out
if "%LIZE_SDK%"=="" set "LIZE_SDK=adapter\vendor"
cl /nologo /std:c++17 /utf-8 /O2 /EHsc /MT /W4 /I"%LIZE_SDK%" /Foout\test.obj tests\adapter.cpp /Feout\adapter-test.exe || exit /b 1
out\adapter-test.exe || exit /b 1
cl /nologo /std:c++17 /utf-8 /O2 /EHsc /MT /W4 /LD /I"%LIZE_SDK%" /Foout\addon.obj adapter\addon.cpp /link /OUT:out\LizeRemote.asi /IMPLIB:out\addon.lib /DYNAMICBASE /NXCOMPAT
exit /b %errorlevel%
