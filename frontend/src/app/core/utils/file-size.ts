const UNITS = ['o', 'Ko', 'Mo', 'Go'];

export function formatFileSize(bytes: number): string {
  let value = bytes;
  let unitIndex = 0;
  while (value >= 1024 && unitIndex < UNITS.length - 1) {
    value /= 1024;
    unitIndex++;
  }
  return `${value.toLocaleString('fr-FR', { maximumFractionDigits: 1 })} ${UNITS[unitIndex]}`;
}