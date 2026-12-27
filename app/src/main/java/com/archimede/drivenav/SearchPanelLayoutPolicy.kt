package com.archimede.drivenav

internal object SearchPanelLayoutPolicy{
 /** Side panel only for a landscape window whose available area is also wide. All values in dp. */
 fun wide(width:Float,height:Float,windowWidth:Int,windowHeight:Int):Boolean=
  windowWidth>windowHeight&&width>=560f&&width>height*1.25f
}
