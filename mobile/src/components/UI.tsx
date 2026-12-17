import React from 'react';
import { View, Text, TouchableOpacity, TextInput, StyleSheet, ViewStyle } from 'react-native';
export const C = { bg:'#090F19', panel:'#111C2B', panel2:'#172437', line:'#24364C', text:'#F4F7FB', muted:'#91A1B5', green:'#35D39A', red:'#FF6678', amber:'#FFC66D', blue:'#65A9FF' };
export function Card({ children, style }: { children: React.ReactNode; style?: ViewStyle }) { return <View style={[u.card, style]}>{children}</View>; }
export function Label({ children }: { children: string }) { return <Text style={u.label}>{children}</Text>; }
export function Btn({ title, onPress, kind='primary' }: { title: string; onPress: () => void; kind?: 'primary'|'ghost' }) {
 return <TouchableOpacity onPress={onPress} style={[u.btn, kind==='ghost' && u.ghost]}><Text style={[u.btnText, kind==='ghost' && {color:C.text}]}>{title}</Text></TouchableOpacity>;
}
export function Field({ label, value, onChange, keyboardType='default', suffix }: { label:string; value:string; onChange:(v:string)=>void; keyboardType?:any; suffix?:string }) {
 return <View style={{marginBottom:14}}><Text style={u.label}>{label}</Text><View style={u.field}><TextInput value={value} onChangeText={onChange} keyboardType={keyboardType} placeholderTextColor={C.muted} style={u.input}/>{suffix ? <Text style={{color:C.muted}}>{suffix}</Text> : null}</View></View>;
}
export const u = StyleSheet.create({
 card:{backgroundColor:C.panel,borderColor:C.line,borderWidth:1,borderRadius:18,padding:16,marginBottom:12},
 label:{color:C.muted,fontSize:12,fontWeight:'700',letterSpacing:1,marginBottom:8},
 btn:{backgroundColor:C.green,borderRadius:13,paddingVertical:15,alignItems:'center',marginTop:8},
 ghost:{backgroundColor:C.panel2,borderWidth:1,borderColor:C.line},
 btnText:{color:'#062016',fontWeight:'900',fontSize:14},
 field:{backgroundColor:C.panel2,borderWidth:1,borderColor:C.line,borderRadius:12,paddingHorizontal:13,flexDirection:'row',alignItems:'center'},
 input:{color:C.text,fontSize:16,paddingVertical:13,flex:1}
});
