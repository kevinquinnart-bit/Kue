package art.kquinn.kuetv
object CheckTrust { fun ask(c: android.content.Context) = TvDebugging.trust(c).toString() + " " + TvDebugging.trouble }
