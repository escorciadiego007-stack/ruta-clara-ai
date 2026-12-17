import React, { useEffect, useMemo, useState } from 'react';
import * as Speech from 'expo-speech';
import { Alert, ScrollView, Text, TouchableOpacity, View } from 'react-native';
import { Card, Label, Btn, Field, C } from '../src/components/UI';
import { DriverSettings, Offer, DEFAULT_SETTINGS } from '../src/lib/types';
import { evaluateOffer, cop } from '../src/lib/profitability';
import { loadSettings, saveSettings, loadOffers, saveOffers } from '../src/lib/storage';

type Tab = 'INICIO' | 'ANALIZAR' | 'HISTORIAL' | 'AJUSTES';
type Mode = 'ASISTIDO' | 'AUTOMÁTICO';
export default function Home() {
 const [tab,setTab]=useState<Tab>('INICIO'),[mode,setMode]=useState<Mode>('ASISTIDO');
 const [voiceActive,setVoiceActive]=useState(false);
 const [settings,setSettings]=useState<DriverSettings>(DEFAULT_SETTINGS),[offers,setOffers]=useState<Offer[]>([]);
 const [fare,setFare]=useState('18000'),[km,setKm]=useState('6.5'),[minutes,setMinutes]=useState('22'),[platform,setPlatform]=useState('Uber');
 const [origin,setOrigin]=useState('Punto de recogida'),[destination,setDestination]=useState('Destino del viaje');
 useEffect(()=>{(async()=>{setSettings(await loadSettings());setOffers(await loadOffers());})();},[]);
 const result=useMemo(()=>evaluateOffer({fare:Number(fare)||0,km:Number(km)||0.01,minutes:Number(minutes)||1},settings),[fare,km,minutes,settings]);
 const today=offers.filter(o=>new Date(o.createdAt).toDateString()===new Date().toDateString());
 const net=today.filter(o=>o.decision==='ACEPTAR'&&!o.reason.startsWith('SIMULACIÓN:')).reduce((a,o)=>a+o.estimatedNet,0);
 function toggleVoice(){
  if(voiceActive){Speech.stop();setVoiceActive(false);return;}
  setVoiceActive(true);
  Speech.speak('RUTA CLARA AI activado. Estoy listo para analizar tus viajes',{language:'es-CO',rate:1.05});
 }
 async function persistOffer(item: Offer){
  const next=[item,...offers];setOffers(next);await saveOffers(next);
  Alert.alert('Decisión guardada',item.decision+'\\n'+item.reason+'\\nGanancia neta estimada: '+cop(item.estimatedNet));
 }
 async function analyze(){
  const f=Number(fare),k=Number(km),m=Number(minutes);
  if(fare.trim()===''||km.trim()===''||minutes.trim()===''||!Number.isFinite(f)||!Number.isFinite(k)||!Number.isFinite(m)||f<0||k<=0||m<=0){Alert.alert('Revisa los datos','Ingresa un pago válido y valores positivos para kilómetros y minutos.');return;}
  const r=evaluateOffer({fare:f,km:k,minutes:m},settings);
  const base:Offer={id:Date.now().toString(),origin,destination,km:k,minutes:m,fare:f,platform,createdAt:new Date().toISOString(),decision:r.decision,grossPerKm:r.grossPerKm,estimatedNet:r.estimatedNet,netPerKm:r.netPerKm,reason:r.reason};
  if(mode==='AUTOMÁTICO'){
   await persistOffer({...base,reason:'SIMULACIÓN: '+r.reason+' No se acepta ni rechaza ningún viaje real.'});
  } else {
   Alert.alert('Recomendación: '+r.decision, r.reason+'\\nNeto estimado: '+cop(r.estimatedNet)+'\\n\\nLa decisión final es tuya.',[
    {text:'Yo acepto',onPress:()=>{void persistOffer({...base,decision:'ACEPTAR',reason:'Decisión confirmada por el conductor. Recomendación: '+r.decision+'.'});}},
    {text:'Yo rechazo',style:'destructive',onPress:()=>{void persistOffer({...base,decision:'RECHAZAR',reason:'Decisión confirmada por el conductor. Recomendación: '+r.decision+'.'});}},
    {text:'Solo revisar',onPress:()=>{void persistOffer({...base,decision:'REVISAR',reason:'Oferta guardada para revisión del conductor. Recomendación: '+r.decision+'.'});}},
   ]);
  }
 }
 async function update<K extends keyof DriverSettings>(key:K,value:string){const next={...settings,[key]:Number(value)||0};setSettings(next);await saveSettings(next);}
 const tabs:Tab[]=['INICIO','ANALIZAR','HISTORIAL','AJUSTES'];
 return <View style={{flex:1,backgroundColor:C.bg}}>
  <View style={{paddingHorizontal:20,paddingTop:20,paddingBottom:12}}><Text style={{color:C.green,fontSize:11,fontWeight:'900',letterSpacing:2}}>COPILOTO DEL CONDUCTOR</Text><Text style={{color:C.text,fontSize:25,fontWeight:'900'}}>RUTA CLARA AI</Text></View>
  <ScrollView contentContainerStyle={{paddingHorizontal:18,paddingBottom:24}}>
   {tab==='INICIO'&&<><Text style={{color:C.muted,marginBottom:14}}>Tu jornada, bajo control.</Text>
    <Card><Label>ASISTENTE DE VOZ</Label><Btn title={voiceActive?'DESACTIVAR ASISTENTE':'ACTIVAR ASISTENTE DE VOZ'} onPress={toggleVoice}/><Text style={{color:C.muted,fontSize:12,marginTop:8}}>{voiceActive?'Asistente activado. Puedes detenerlo cuando quieras.':'Al activarlo, RUTA CLARA AI confirma que está listo para analizar tus viajes.'}</Text></Card>
    <Card><Label>GANANCIA NETA ESTIMADA HOY</Label><Text style={{color:C.green,fontSize:32,fontWeight:'900'}}>{cop(net)}</Text><Text style={{color:C.muted,fontSize:12}}>Basada en los análisis guardados; no son datos de las plataformas.</Text></Card>
    <View style={{flexDirection:'row',gap:10}}><Card style={{flex:1}}><Label>OFERTAS</Label><Text style={{color:C.text,fontSize:25,fontWeight:'900'}}>{today.length}</Text></Card><Card style={{flex:1}}><Label>ACEPTABLES</Label><Text style={{color:C.green,fontSize:25,fontWeight:'900'}}>{today.filter(o=>o.decision==='ACEPTAR').length}</Text></Card></View>
    <Card><Label>MODO DE FUNCIONAMIENTO</Label><View style={{flexDirection:'row',gap:8}}>{(['ASISTIDO','AUTOMÁTICO'] as Mode[]).map(m=><TouchableOpacity key={m} onPress={()=>setMode(m)} style={{flex:1,padding:12,borderRadius:12,backgroundColor:mode===m?'#16442f':C.panel2,borderWidth:1,borderColor:mode===m?C.green:C.line}}><Text style={{color:mode===m?C.green:C.text,textAlign:'center',fontWeight:'900',fontSize:12}}>{m}</Text></TouchableOpacity>)}</View><Text style={{color:C.muted,marginTop:10,fontSize:12}}>{mode==='ASISTIDO'?'Te recomienda; tú decides si aceptas o rechazas.':'Modo de prueba: evalúa tus reglas, pero no acepta viajes ni controla otras aplicaciones.'}</Text></Card>
    <Btn title="ANALIZAR UNA OFERTA" onPress={()=>setTab('ANALIZAR')}/>
   </>}
   {tab==='ANALIZAR'&&<><Text style={{color:C.text,fontSize:21,fontWeight:'900',marginBottom:12}}>Evaluar viaje</Text><Card><Field label="APLICACIÓN DE VIAJES" value={platform} onChange={setPlatform}/><Field label="ORIGEN" value={origin} onChange={setOrigin}/><Field label="DESTINO" value={destination} onChange={setDestination}/><Field label="VALOR OFRECIDO" value={fare} onChange={setFare} keyboardType="numeric" suffix="COP"/><Field label="DISTANCIA TOTAL" value={km} onChange={setKm} keyboardType="decimal-pad" suffix="km"/><Field label="DURACIÓN ESTIMADA" value={minutes} onChange={setMinutes} keyboardType="numeric" suffix="min"/></Card><Card><Label>RESULTADO DEL ANÁLISIS</Label><Text style={{fontSize:25,fontWeight:'900',color:result.decision==='ACEPTAR'?C.green:result.decision==='RECHAZAR'?C.red:C.amber}}>{result.decision}</Text><Text style={{color:C.muted,marginTop:6}}>{result.reason}</Text><View style={{height:1,backgroundColor:C.line,marginVertical:14}}/>{[['Ingreso bruto por km',cop(result.grossPerKm)],['Costo estimado por km',cop(result.costPerKm)],['Ganancia neta estimada',cop(result.estimatedNet)],['Ganancia neta por km',cop(result.netPerKm)],['Ganancia neta por hora',cop(result.netPerHour)]].map(([label,value])=><View key={label} style={{flexDirection:'row',justifyContent:'space-between',marginVertical:6}}><Text style={{color:C.muted,fontSize:12}}>{label}</Text><Text style={{color:C.text,fontWeight:'800'}}>{value}</Text></View>)}<Btn title="GUARDAR ANÁLISIS" onPress={analyze}/></Card></>}
   {tab==='HISTORIAL'&&<><Text style={{color:C.text,fontSize:21,fontWeight:'900',marginBottom:12}}>Historial de ofertas</Text>{offers.length?offers.map(o=><Card key={o.id}><Text style={{color:C.text,fontWeight:'800'}}>{o.platform} · {o.origin} → {o.destination}</Text><Text style={{color:C.muted,marginTop:6}}>{new Date(o.createdAt).toLocaleString('es-CO')} · {o.km} km · {cop(o.fare)}</Text><Text style={{color:o.decision==='ACEPTAR'?C.green:o.decision==='RECHAZAR'?C.red:C.amber,fontWeight:'900',marginTop:6}}>{o.decision} · Neto: {cop(o.estimatedNet)}</Text><Text style={{color:C.muted,fontSize:12,marginTop:5}}>{o.reason}</Text></Card>):<Card><Text style={{color:C.muted}}>Tu historial aparecerá aquí después del primer análisis.</Text></Card>}</>}
   {tab==='AJUSTES'&&<><Text style={{color:C.text,fontSize:21,fontWeight:'900',marginBottom:12}}>Tu rentabilidad</Text><Card><Field label="MÍNIMO DE INGRESO BRUTO POR KM" value={String(settings.minimumPerKm)} onChange={v=>update('minimumPerKm',v)} keyboardType="numeric" suffix="COP/km"/><Field label="PRECIO DEL COMBUSTIBLE" value={String(settings.fuelPrice)} onChange={v=>update('fuelPrice',v)} keyboardType="numeric" suffix="COP/L"/><Field label="RENDIMIENTO DEL VEHÍCULO" value={String(settings.kmPerLiter)} onChange={v=>update('kmPerLiter',v)} keyboardType="decimal-pad" suffix="km/L"/><Field label="MANTENIMIENTO POR KM" value={String(settings.maintenancePerKm)} onChange={v=>update('maintenancePerKm',v)} keyboardType="numeric" suffix="COP/km"/><Field label="OTROS COSTOS POR KM" value={String(settings.otherCostPerKm)} onChange={v=>update('otherCostPerKm',v)} keyboardType="numeric" suffix="COP/km"/><Field label="OBJETIVO DE GANANCIA NETA POR HORA" value={String(settings.targetNetPerHour)} onChange={v=>update('targetNetPerHour',v)} keyboardType="numeric" suffix="COP/h"/></Card><Text style={{color:C.muted,fontSize:12}}>Los cálculos son estimaciones. Ajusta los costos a tu vehículo y gastos reales.</Text></>}
  </ScrollView>
  <View style={{flexDirection:'row',borderTopWidth:1,borderTopColor:C.line,backgroundColor:'#0D1725',paddingBottom:8,paddingTop:9}}>{tabs.map(t=><TouchableOpacity key={t} onPress={()=>setTab(t)} style={{flex:1,alignItems:'center',paddingVertical:8}}><Text style={{color:tab===t?C.green:C.muted,fontWeight:'900',fontSize:10}}>{t}</Text></TouchableOpacity>)}</View>
 </View>;
}
