package com.archimede.drivenav

import java.io.Closeable

/** Process-wide readers/exclusive switch. A route or free-drive reader always
 * holds its lease until its worker has actually closed resources, even on cancel.
 * No monitor is held across I/O and no UI thread waits for a reader. */
internal class NationalUseGate{
 private var readers=0
 private var switching=false
 @Synchronized fun acquire():Closeable{
  check(!switching){"Aggiornamento cartografia in corso"}
  readers++
  return object:Closeable{
   private var closed=false
   override fun close(){
    synchronized(this@NationalUseGate){
     if(!closed){closed=true;readers--;check(readers>=0)}
    }
   }
  }
 }
 fun <T> exclusive(block:()->T):T{
  synchronized(this){
   check(!switching&&readers==0){"Cartografia ancora in uso: termina il calcolo e riprova"}
   switching=true
  }
  try{return block()}finally{synchronized(this){switching=false}}
 }
}
