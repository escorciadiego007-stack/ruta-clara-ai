import AsyncStorage from '@react-native-async-storage/async-storage';
import { DriverSettings, Offer, DEFAULT_SETTINGS } from './types';
const SETTINGS = 'ruta-clara-settings-v1', OFFERS = 'ruta-clara-offers-v1';
export async function loadSettings(): Promise<DriverSettings> {
  try { const raw = await AsyncStorage.getItem(SETTINGS); return raw ? { ...DEFAULT_SETTINGS, ...JSON.parse(raw) } : DEFAULT_SETTINGS; }
  catch { return DEFAULT_SETTINGS; }
}
export async function saveSettings(s: DriverSettings) { await AsyncStorage.setItem(SETTINGS, JSON.stringify(s)); }
export async function loadOffers(): Promise<Offer[]> {
  try { return JSON.parse((await AsyncStorage.getItem(OFFERS)) || '[]'); } catch { return []; }
}
export async function saveOffers(items: Offer[]) { await AsyncStorage.setItem(OFFERS, JSON.stringify(items.slice(0, 300))); }
