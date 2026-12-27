package com.archimede.drivenav

import org.junit.Assert.*
import org.junit.Test

class SearchPanelLayoutPolicyTest{
 @Test fun portraitHeadUnitStaysBottomSheetWithKeyboard(){
  assertFalse(SearchPanelLayoutPolicy.wide(768f,900f,768,1024))
  assertFalse(SearchPanelLayoutPolicy.wide(768f,420f,768,1024))
  assertFalse(SearchPanelLayoutPolicy.wide(768f,400f,768,816))
 }
 @Test fun landscapeKeepsSidePanel(){
  assertTrue(SearchPanelLayoutPolicy.wide(800f,300f,800,360))
  assertFalse(SearchPanelLayoutPolicy.wide(500f,300f,800,360))
 }
}
