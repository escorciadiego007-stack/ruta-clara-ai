import AsyncStorage from '@react-native-async-storage/async-storage';
import { DriverSettings, Offer, DEFAULT_SETTINGS } from './types';
const SETTINGS = 'ruta-clara-settings-v1', OFFERS = 'ruta-clara-offers-v1';
export async function loadSettings(): Promise<DriverSettings> {
  try {
    const raw = await AsyncStorage.getItem(SETTINGS);
    const saved = raw ? JSON.parse(raw) : {};
    return {
      ...DEFAULT_SETTINGS,
      ...saved,
      pricePerKm: Number.isFinite(Number(saved.pricePerKm ?? saved.minimumPerKm)) ? Number(saved.pricePerKm ?? saved.minimumPerKm) : DEFAULT_SETTINGS.pricePerKm,
      minimumFare: Number.isFinite(Number(saved.minimumFare)) && Number(saved.minimumFare) >= 0 ? Number(saved.minimumFare) : DEFAULT_SETTINGS.minimumFare,
      minimumPerKm: Number.isFinite(Number(saved.pricePerKm ?? saved.minimumPerKm)) ? Number(saved.pricePerKm ?? saved.minimumPerKm) : DEFAULT_SETTINGS.minimumPerKm,
      fuelPrice: 0,
      kmPerLiter: 0,
      maintenancePerKm: 0,
      otherCostPerKm: 0,
      maxPickupDistanceKm: !Number.isFinite(Number(saved.maxPickupDistanceKm)) || Number(saved.maxPickupDistanceKm) === 5 ? 50 : Number(saved.maxPickupDistanceKm)
    };
  } catch { return DEFAULT_SETTINGS; }
}
export async function saveSettings(s: DriverSettings) {
  const normalized: DriverSettings = { ...s, minimumPerKm: s.pricePerKm, fuelPrice: 0, kmPerLiter: 0, maintenancePerKm: 0, otherCostPerKm: 0 };
  await AsyncStorage.setItem(SETTINGS, JSON.stringify(normalized));
}
export async function loadOffers(): Promise<Offer[]> {
  try { return JSON.parse((await AsyncStorage.getItem(OFFERS)) || '[]'); } catch { return []; }
}
export async function saveOffers(items: Offer[]) { await AsyncStorage.setItem(OFFERS, JSON.stringify(items.slice(0, 300))); }
