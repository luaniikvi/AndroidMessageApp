/** Permissions used by the sign-in and call journey on a disposable emulator. */
export function signInPermissions(sdk: number): string[] {
  if (!Number.isInteger(sdk) || sdk < 30) throw new Error('Unsupported Android SDK level');
  return sdk >= 33
    ? ['CAMERA', 'RECORD_AUDIO', 'READ_MEDIA_IMAGES', 'POST_NOTIFICATIONS']
    : ['CAMERA', 'RECORD_AUDIO', 'READ_EXTERNAL_STORAGE'];
}
