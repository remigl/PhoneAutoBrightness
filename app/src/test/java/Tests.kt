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

class SubscriptionTests {
    @Test fun changeOnlySensorRemainsSubscribed(){
        var calls = 0
        val sensor = Subscription({ ++calls == 1 }, { error("Arrêt inattendu") })
        for (rate in listOf(120000,500000,120000,800000)) check(sensor.request(rate,true))
        check(calls == 1)
    }
    @Test fun continuousSensorRejectsDoubleRegistration(){
        var active = false
        val sensor = Subscription({ if(active) false else { active = true; true } }, {active=false})
        for(rate in listOf(120000,500000,120000)) check(sensor.request(rate,false) && active)
        sensor.stop()
        check(!active)
    }
    @Test fun rejectedRateRestoresPrevious(){
        val attempts = mutableListOf<Int>()
        val sensor = Subscription({ attempts.add(it); it == 120000 }, {})
        check(sensor.request(120000,false))
        repeat(5) { check(sensor.request(500000,false)) }
        check(attempts == listOf(120000,500000,120000))
    }
    @Test fun unavailableSensor(){
        check(!Subscription({false},{}).request(120000,true))
    }
}
