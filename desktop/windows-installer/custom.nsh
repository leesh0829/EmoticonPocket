!include "${PROJECT_DIR}\windows-installer\generated\owned-files.nsh"

!macro customRemoveFiles
  ; Stage only package-owned files on the installation volume. Unknown files
  ; remain in place, and a failed move restores the complete old application.
  IfFileExists "$INSTDIR\*.*" 0 toy_remove_done
  ClearErrors
  GetTempFileName $R9 "$INSTDIR"
  IfErrors toy_prepare_failed
  Delete "$R9"
  CreateDirectory "$R9"
  IfErrors toy_prepare_failed
  !insertmacro ToyStageOwnedFiles "$R9"
  !insertmacro ToyDiscardOwnedBackup "$R9"
  Delete "$INSTDIR\${UNINSTALL_FILENAME}"
  Delete "$INSTDIR\uninstallerIcon.ico"
  SetOutPath $TEMP
  !insertmacro ToyRemoveEmptyOwnedDirectories
  RMDir "$INSTDIR"
  Goto toy_remove_done
  toy_prepare_failed:
    SetErrorLevel 1
    Abort "설치 폴더에 안전한 임시 백업을 만들지 못했습니다. 기존 파일을 유지했습니다."
  toy_remove_done:
  ${IfNot} ${isUpdated}
    ReadRegDWORD $R0 SHELL_CONTEXT "${INSTALL_REGISTRY_KEY}" ToyProgramShortcut
    ${If} $R0 == 1
      Delete "$DESKTOP\Program\${SHORTCUT_NAME}.lnk"
    ${EndIf}
  ${EndIf}
  ; Nonempty user-owned directories intentionally remain.
  ClearErrors
!macroend

!macro customInstall
  IfFileExists "$DESKTOP\Program\*.*" 0 toy_shortcut_done
  IfFileExists "$newDesktopLink" toy_create_program_link
  IfFileExists "$DESKTOP\Program\${SHORTCUT_NAME}.lnk" 0 toy_shortcut_done
  toy_create_program_link:
    CreateShortCut "$DESKTOP\Program\${SHORTCUT_NAME}.lnk" "$appExe" "" "$appExe"
    WinShell::SetLnkAUMI "$DESKTOP\Program\${SHORTCUT_NAME}.lnk" "${APP_ID}"
    Delete "$newDesktopLink"
    WriteRegDWORD SHELL_CONTEXT "${INSTALL_REGISTRY_KEY}" ToyProgramShortcut 1
  toy_shortcut_done:
!macroend
