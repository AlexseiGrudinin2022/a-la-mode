// Общие ограничения форм согласованы с ru.lookbook.config.Limits.
export const API_BASE = '/api/'
export const APP_EVENTS = {
  offline: 'server-offline',
  sessionExpired: 'session-expired',
} as const
export const LIMITS = {
  login: 40,
  passwordMin: 10,
  passwordMax: 72,
  label: 36,
  eventTip: 500,
  events: 64,
  city: 90,
  temperatureMin: -90,
  temperatureMax: 60,
  recommendations: 6,
  offer: 90,
  productUrl: 600,
  item: 80,
  batch: 24,
  variants: 10_000,
} as const
export const PHOTO = {
  maxSide: 1800,
  cameraWidth: 1600,
  jpegQuality: 0.94,
  minSide: 64,
  cropMin: 24,
  brushMin: 5,
  brushMax: 90,
  brushInitial: 24,
} as const
export const INTERVAL_MS = {
  catalog: 60_000,
  notice: 3_000,
  connection: 30_000,
  weather: 3_600_000,
  geolocation: 5_000,
  positionAge: 600_000,
} as const
export const WEATHER_LINKS = {
  normals: 'https://www.worldclim.org/data/worldclim21.html',
  yandex: 'https://yandex.ru/pogoda/',
  openMeteo: 'https://open-meteo.com/',
} as const
