Realizzare in questo repository una semplice app android nativa in linguaggio Kotlin che mi consenta di effettuare chiamate Http, utilizzi local storage per salvare i vari link da salvare, e soprattutto sia possibile fare widget elaborati.
L'obiettivo principale è poter gestire le luci di casa direttamente dallo smartphone, utilizzando nel mio caso Supla Cloud che ha la possibilità di creare link diretti da chiamare per attivare e disattivare.
Ho già in realtà l'app wifree sul telefono che me lo fa fare, ma i suoi widget sono pessimi e vorrei farli migliori.
In particolare, per ogni luce vorrei poter creare un widget che somigli ad un interruttore di una lampadina, con possibilità di fare turn on e turn off cliccandoci sopra direttamente, e il widget dovrà sempre mostrare in tempo reale lo stato della lampadina, se accesa o spenta, utilizzando colori ovviamente.
Ti do anche un esempio dei link diretti che genero nel mio account supla:

Comodino Sara:
https://svr133.supla.org/direct/346/yAnjdNvSAMf/read
https://svr133.supla.org/direct/346/yAnjdNvSAMf/turn-on
https://svr133.supla.org/direct/346/yAnjdNvSAMf/turn-off
https://svr133.supla.org/direct/346/yAnjdNvSAMf/toggle

Come vedi devo poter mettere un nome specifico alla luce in questione e poi poter inserire le chiamate da fare.

Inoltre per rendere generica l'app potremmo mettere la possibilità di avere diverse tipologie di link da chiamare, che potremo censire sempre nell'app, per ora ovviamente ci sarà solo la tipologia Luci, ma magari in futuro si potrebbe ampliare
