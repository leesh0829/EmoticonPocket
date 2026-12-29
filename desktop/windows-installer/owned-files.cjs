const fs = require('node:fs/promises');
const path = require('node:path');
async function inventory(root) {
  const files = [], directories = [];
  async function visit(directory) {
    for (const entry of await fs.readdir(directory, { withFileTypes: true })) {
      if (/[<>:"|?*\x00-\x1f]/.test(entry.name)) throw Error('Unsafe Windows package filename');
      const file = path.join(directory, entry.name);
      const relative = path.relative(root, file).split(path.sep).join('/');
      if (entry.isSymbolicLink()) throw Error('Package links are not allowed');
      if (entry.isDirectory()) { directories.push(relative); await visit(file); }
      else if (entry.isFile()) files.push(relative);
      else throw Error('Unexpected package entry');
    }
  }
  await visit(root);
  files.sort();
  directories.sort((a,b) => b.split('/').length-a.split('/').length || a.localeCompare(b));
  return { files, directories };
}
const escape = value => value.replaceAll('/', '\\').split('$').join('$$').split('"').join('$\\"');
function render({files, directories}) {
  const backup = '${BACKUP}';
  const names = files.map(escape), dirs = directories.map(escape);
  // Keep each backup path independent of deeply nested native dependency names.
  const backupNames = names.map((_, index) => String(index).padStart(8, '0')+'.bin');
  return [
    '; Generated from this exact staged application. Never enumerate user files at uninstall time.',
    '!macro ToyDiscardOwnedBackup BACKUP',
    ...backupNames.map(name => `  Delete "${backup}\\${name}"`),
    `  RMDir "${backup}"`,
    '!macroend',
    '!macro ToyRestoreOwnedFiles BACKUP',
    '  StrCpy $R8 0',
    ...names.flatMap((name,index) => [
      `  IfFileExists "${backup}\\${backupNames[index]}" 0 toy_restore_next_${index}`,
      '  ClearErrors',
      `  Rename "${backup}\\${backupNames[index]}" "$INSTDIR\\${name}"`,
      '  ${If} ${Errors}', '    StrCpy $R8 1', '  ${EndIf}',
      `  toy_restore_next_${index}:`
    ]),
    '  ${If} $R8 != 0',
    '    SetErrorLevel 1',
    '    Abort "이전 파일 복구를 완료하지 못했습니다. 임시 백업을 보존했습니다: $R9"',
    '  ${EndIf}',
    `  !insertmacro ToyDiscardOwnedBackup "${backup}"`,
    '!macroend',
    '!macro ToyStageOwnedFiles BACKUP',
    ...names.flatMap((name,index) => [
      `  IfFileExists "$INSTDIR\\${name}" 0 toy_stage_next_${index}`,
      `  StrCpy $R6 "$INSTDIR\\${name}"`,
      '  ClearErrors',
      `  Rename "$INSTDIR\\${name}" "${backup}\\${backupNames[index]}"`,
      '  IfErrors toy_move_failed',
      `  toy_stage_next_${index}:`
    ]),
    '  Goto toy_stage_complete',
    '  toy_move_failed:',
    "  System::Call 'kernel32::GetLastError() i.r7'",
    '  GetTempFileName $R5 \"$INSTDIR\"',
    '  FileOpen $R4 \"$R5\" w',
    '  FileWrite $R4 \"Source=$R6$\\r$\\nBackup=$R9$\\r$\\nWin32Error=$7$\\r$\\n\"',
    '  FileClose $R4',
    `  !insertmacro ToyRestoreOwnedFiles "${backup}"`,
    '  SetErrorLevel 1',
    '  Abort "프로그램 파일을 옮기지 못해 이전 상태로 복구했습니다. 앱을 닫은 뒤 다시 시도해 주세요."',
    '  toy_stage_complete:',
    '!macroend',
    '!macro ToyRemoveEmptyOwnedDirectories',
    ...dirs.map(name => `  RMDir "$INSTDIR\\${name}"`),
    '!macroend', ''
  ].join('\n');
}
module.exports = { inventory, render };
