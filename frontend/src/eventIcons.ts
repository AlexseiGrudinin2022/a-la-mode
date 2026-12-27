import {
  Coffee,
  Guitar,
  Trees,
  BriefcaseBusiness,
  Heart,
  PartyPopper,
  Star,
  Camera,
  Plane,
  Music,
  Gift,
  Dumbbell,
  Sun,
  Moon,
  BookOpen,
  Sparkles,
} from 'lucide-react'

export const eventIcons = {
  CAFE: [Coffee, 'Чашка'],
  CONCERT: [Guitar, 'Гитара'],
  WALK: [Trees, 'Парк'],
  OFFICE: [BriefcaseBusiness, 'Портфель'],
  DATE: [Heart, 'Сердце'],
  PARTY: [PartyPopper, 'Праздник'],
  STAR: [Star, 'Звезда'],
  CAMERA: [Camera, 'Камера'],
  PLANE: [Plane, 'Самолёт'],
  MUSIC: [Music, 'Музыка'],
  GIFT: [Gift, 'Подарок'],
  SPORT: [Dumbbell, 'Спорт'],
  SUN: [Sun, 'Солнце'],
  MOON: [Moon, 'Луна'],
  BOOK: [BookOpen, 'Книга'],
  SPARKLES: [Sparkles, 'Искры'],
} as const

export type EventIcon = keyof typeof eventIcons
