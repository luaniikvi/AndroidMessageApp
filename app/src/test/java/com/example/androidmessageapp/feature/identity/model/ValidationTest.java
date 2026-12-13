package com.example.androidmessageapp.feature.identity.model;
import org.junit.Test;
import static org.junit.Assert.*;
public class ValidationTest {
 @Test public void normalizesOnlyEmail() { assertEquals("name@site.org",Validation.email(" Name@Site.org ")); assertEquals(" password ",Validation.password(" password ")); }
 @Test(expected=IllegalArgumentException.class) public void rejectsBlankName() { Validation.text("  ",50,true); }
 @Test(expected=IllegalArgumentException.class) public void rejectsLongBio() { Validation.text(new String(new char[201]).replace('\0','a'),200,false); }
 @Test(expected=IllegalArgumentException.class) public void rejectsShortPassword() { Validation.password("short"); }
 @Test(expected=IllegalArgumentException.class) public void rejectsNonCanonicalId() { Validation.id("1-1-1-1-1"); }
 @Test public void countsUnicodeCodePoints() { assertEquals("\uD83D\uDE00",Validation.text("\uD83D\uDE00",1,true)); }
}