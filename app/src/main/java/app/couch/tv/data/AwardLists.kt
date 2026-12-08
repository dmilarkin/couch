package app.couch.tv.data

/**
 * Award winners that don't come from any API, as (title, film year). Matched to your library by
 * title and year (a year either side is accepted, since providers often list the release year).
 * Newest first.
 */
object AwardLists {

    /** Academy Award for Best Picture, by the film's year. */
    val BEST_PICTURE: List<Pair<String, Int>> = listOf(
        "One Battle After Another" to 2025, "Anora" to 2024, "Oppenheimer" to 2023,
        "Everything Everywhere All at Once" to 2022, "CODA" to 2021, "Nomadland" to 2020,
        "Parasite" to 2019, "Green Book" to 2018, "The Shape of Water" to 2017, "Moonlight" to 2016,
        "Spotlight" to 2015, "Birdman" to 2014, "12 Years a Slave" to 2013, "Argo" to 2012,
        "The Artist" to 2011, "The King's Speech" to 2010, "The Hurt Locker" to 2009,
        "Slumdog Millionaire" to 2008, "No Country for Old Men" to 2007, "The Departed" to 2006,
        "Crash" to 2005, "Million Dollar Baby" to 2004, "The Lord of the Rings: The Return of the King" to 2003,
        "Chicago" to 2002, "A Beautiful Mind" to 2001, "Gladiator" to 2000, "American Beauty" to 1999,
        "Shakespeare in Love" to 1998, "Titanic" to 1997, "The English Patient" to 1996, "Braveheart" to 1995,
        "Forrest Gump" to 1994, "Schindler's List" to 1993, "Unforgiven" to 1992,
        "The Silence of the Lambs" to 1991, "Dances with Wolves" to 1990, "Driving Miss Daisy" to 1989,
        "Rain Man" to 1988, "The Last Emperor" to 1987, "Platoon" to 1986, "Out of Africa" to 1985,
        "Amadeus" to 1984, "Terms of Endearment" to 1983, "Gandhi" to 1982, "Chariots of Fire" to 1981,
        "Ordinary People" to 1980, "Kramer vs. Kramer" to 1979, "The Deer Hunter" to 1978, "Annie Hall" to 1977,
        "Rocky" to 1976, "One Flew Over the Cuckoo's Nest" to 1975, "The Godfather Part II" to 1974,
        "The Sting" to 1973, "The Godfather" to 1972, "The French Connection" to 1971, "Patton" to 1970,
        "Midnight Cowboy" to 1969, "Oliver!" to 1968, "In the Heat of the Night" to 1967,
        "A Man for All Seasons" to 1966, "The Sound of Music" to 1965, "My Fair Lady" to 1964, "Tom Jones" to 1963,
        "Lawrence of Arabia" to 1962, "West Side Story" to 1961, "The Apartment" to 1960, "Ben-Hur" to 1959,
        "Gigi" to 1958, "The Bridge on the River Kwai" to 1957, "Around the World in 80 Days" to 1956,
        "Marty" to 1955, "On the Waterfront" to 1954, "From Here to Eternity" to 1953,
        "The Greatest Show on Earth" to 1952, "An American in Paris" to 1951, "All About Eve" to 1950,
        "All the King's Men" to 1949, "Hamlet" to 1948, "Gentleman's Agreement" to 1947,
        "The Best Years of Our Lives" to 1946, "The Lost Weekend" to 1945, "Going My Way" to 1944,
        "Casablanca" to 1942, "Mrs. Miniver" to 1942, "How Green Was My Valley" to 1941, "Rebecca" to 1940,
        "Gone with the Wind" to 1939, "You Can't Take It with You" to 1938, "The Life of Emile Zola" to 1937,
        "The Great Ziegfeld" to 1936, "Mutiny on the Bounty" to 1935, "It Happened One Night" to 1934,
        "Cavalcade" to 1933, "Grand Hotel" to 1932, "Cimarron" to 1931, "All Quiet on the Western Front" to 1930,
        "The Broadway Melody" to 1929, "Wings" to 1927,
    )

    /** Cannes Palme d'Or, by festival year (shared prizes listed together). */
    val PALME_DOR: List<Pair<String, Int>> = listOf(
        "Fjord" to 2026, "It Was Just an Accident" to 2025, "Anora" to 2024, "Anatomy of a Fall" to 2023,
        "Triangle of Sadness" to 2022, "Titane" to 2021, "Parasite" to 2019, "Shoplifters" to 2018,
        "The Square" to 2017, "I, Daniel Blake" to 2016, "Dheepan" to 2015, "Winter Sleep" to 2014,
        "Blue Is the Warmest Colour" to 2013, "Amour" to 2012, "The Tree of Life" to 2011,
        "Uncle Boonmee Who Can Recall His Past Lives" to 2010, "The White Ribbon" to 2009, "The Class" to 2008,
        "4 Months, 3 Weeks and 2 Days" to 2007, "The Wind That Shakes the Barley" to 2006, "L'Enfant" to 2005,
        "Fahrenheit 9/11" to 2004, "Elephant" to 2003, "The Pianist" to 2002, "The Son's Room" to 2001,
        "Dancer in the Dark" to 2000, "Rosetta" to 1999, "Eternity and a Day" to 1998, "Taste of Cherry" to 1997,
        "The Eel" to 1997, "Secrets & Lies" to 1996, "Underground" to 1995, "Pulp Fiction" to 1994,
        "The Piano" to 1993, "Farewell My Concubine" to 1993, "The Best Intentions" to 1992, "Barton Fink" to 1991,
        "Wild at Heart" to 1990, "Sex, Lies, and Videotape" to 1989, "Pelle the Conqueror" to 1988,
        "Under the Sun of Satan" to 1987, "The Mission" to 1986, "When Father Was Away on Business" to 1985,
        "Paris, Texas" to 1984, "The Ballad of Narayama" to 1983, "Missing" to 1982, "Yol" to 1982,
        "Man of Iron" to 1981, "All That Jazz" to 1980, "Kagemusha" to 1980, "Apocalypse Now" to 1979,
        "The Tin Drum" to 1979, "The Tree of Wooden Clogs" to 1978, "Padre Padrone" to 1977, "Taxi Driver" to 1976,
        "The Conversation" to 1974, "Scarecrow" to 1973, "The Go-Between" to 1971, "MASH" to 1970,
        "If...." to 1969, "Blowup" to 1967, "A Man and a Woman" to 1966, "The Umbrellas of Cherbourg" to 1964,
        "The Leopard" to 1963, "La Dolce Vita" to 1960, "Black Orpheus" to 1959, "The Cranes Are Flying" to 1958,
        "Friendly Persuasion" to 1957, "Marty" to 1955,
    )
}
