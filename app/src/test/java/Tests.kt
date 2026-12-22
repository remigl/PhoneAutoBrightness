package fr.phoneauto.brightness
import org.junit.Test
class Tests {
    @Test fun profilesRise(){
        for(points in profiles.values){
            var prev=0
            for(lux in 0..15000){
                val next=target(lux.toFloat(),points,1,100)
                check(next in prev..255)
                prev=next
            }
        }
    }
    @Test fun bounds(){
        check(target(0f,profiles.values.first(),20,80)==51)
        check(target(90000f,profiles.values.first(),20,80)==204)
    }
    @Test fun noise(){
        val f=Filter()
        check(!f.accept(Float.NaN,90) && !f.accept(-2f,60))
        check(f.accept(500f,60) && !f.accept(502f,60))
        check(f.accept(0f,60))
    }
    @Test fun correction(){
        check(learn(19,80)==20 && learn(-18,-50)==-20 && learn(0,20)==5)
    }
}
