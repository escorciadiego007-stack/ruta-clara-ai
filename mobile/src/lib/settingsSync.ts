import { DriverSettings } from './types';

export type AutomationConfig = {
  enabled: boolean;
  pricePerKm: number;
  otherCostPerKm: number;
  maxPickupDistanceKm: number;
};

export type AutomationConfigBridge = {
  setAutomationConfig(config: AutomationConfig): Promise<boolean>;
  getAutomationConfig(): Promise<AutomationConfig>;
};

/** Guarda y verifica solo los criterios operativos vigentes de DE. */
export async function syncSettingsToDE(
  bridge: AutomationConfigBridge,
  settings: DriverSettings,
  enabled: boolean
): Promise<AutomationConfig> {
  const expected: AutomationConfig = {
    enabled,
    pricePerKm: settings.pricePerKm,
    otherCostPerKm: settings.otherCostPerKm,
    maxPickupDistanceKm: settings.maxPickupDistanceKm
  };
  const saved = await bridge.setAutomationConfig(expected);
  if (saved !== true) throw new Error('Android no confirmó el guardado de los ajustes.');
  const actual = await bridge.getAutomationConfig();
  const keys: (keyof AutomationConfig)[] = ['enabled', 'pricePerKm', 'otherCostPerKm', 'maxPickupDistanceKm'];
  const mismatch = keys.filter(key =>
    typeof actual?.[key] !== (key === 'enabled' ? 'boolean' : 'number') ||
    (key === 'enabled'
      ? actual[key] !== expected[key]
      : !Number.isFinite(Number(actual[key])) ||
        Math.abs(Number(actual[key]) - Number(expected[key])) > 0.01)
  );
  if (mismatch.length) throw new Error('DE no confirmó estos ajustes: ' + mismatch.join(', '));
  return actual;
}
