package com.cinandro.tv.data.seed

import com.cinandro.tv.domain.model.FavoritePerson
import com.cinandro.tv.domain.model.MediaCredit
import com.cinandro.tv.domain.model.MediaItem
import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.domain.model.PersonItem
import com.cinandro.tv.domain.model.PersonRole
import com.cinandro.tv.domain.model.UserMediaInteraction

/**
 * Starter interconnected TMDB metadata cache so person-centric recommendations and
 * intersection filters work immediately on first launch even before live TMDB sync.
 * Video playback uses real 16-source embed providers & TMDB official trailers—zero sample videos.
 */
object OfflineCinemaSeed {

    val people: List<PersonItem> = listOf(
        PersonItem(525, "Christopher Nolan", "Directing", "/xuAIuYSmsUzKlUMBFGVZaWsY3DZ.jpg", "Zaman kurgusu, pratik görsel efektler ve çok katmanlı anlatımıyla tanınan Britanyalı-Amerikalı yönetmen ve senarist.", "1970-07-30", "Londra, Birleşik Krallık"),
        PersonItem(137427, "Denis Villeneuve", "Directing", "/zdDx9Xs93UIrJdyZ3yA878x5Q4t.jpg", "Atmosferik bilim kurgu ve gerilim sinemasının önde gelen Kanadalı yönetmeni.", "1967-10-03", "Trois-Rivières, Kanada"),
        PersonItem(21684, "Bong Joon-ho", "Directing", "/stzT0N2f5uX1pE4n7Q4t1xV5V6f.jpg", "Kara mizah, sınıf gerilimi ve türler arası geçişleriyle tanınan Oscar ödüllü Güney Koreli yönetmen.", "1969-09-14", "Daegu, Güney Kore"),
        PersonItem(10099, "Park Chan-wook", "Directing", "/bV0v0g7jC6Z3sK7M1xS1i9S3V9x.jpg", "Görsel simetri ve intikam temalı psikolojik gerilimleriyle ünlü Güney Koreli yönetmen.", "1963-08-23", "Seul, Güney Kore"),
        PersonItem(7467, "David Fincher", "Directing", "/tpEczFclQZeKAiCeKZZ0adRvtfz.jpg", "Karanlık psikolojik gerilimler ve titiz kamera işçiliğiyle tanınan Amerikalı yönetmen.", "1962-08-28", "Denver, ABD"),
        PersonItem(66633, "Vince Gilligan", "Writing", "/uFh3Or9S9X9F8xR1n4x4j2N5M4y.jpg", "Karakter dönüşümü ve gerilim inşasında ustalaşmış Amerikalı dizi yaratıcısı ve senarist.", "1967-02-10", "Richmond, ABD"),
        PersonItem(1224143, "Craig Mazin", "Writing", "/uEh5S8N2nN1rP3B6mL1F5wK5s2W.jpg", "Tarihsel dramalar ve distopik uyarlamalarıyla tanınan senarist ve dizi yaratıcısı.", "1971-04-08", "Brooklyn, ABD"),
        PersonItem(1372692, "Dan Erickson", "Writing", "/r4W5sT9vB1L5M9sX6K2D7qP4M2L.jpg", "Kurumsal distopya dizisi Severance'ın yaratıcısı ve baş senaristi.", "1984-01-26", "Olympia, ABD"),
        PersonItem(2037, "Cillian Murphy", "Acting", "/llkbyWKwpfowZ6C8peBjIV9jj99.jpg", "Nolan filmleri ve Peaky Blinders başrolüyle tanınan İrlandalı aktör.", "1976-05-25", "Douglas, İrlanda"),
        PersonItem(3894, "Christian Bale", "Acting", "/qCpZn2e3dimwbryLnqxZuI88PTi.jpg", "Fiziksel dönüşümleri ve yoğun dramatik performanslarıyla tanınan Britanyalı aktör.", "1974-01-30", "Haverfordwest, Galler"),
        PersonItem(1190668, "Timothée Chalamet", "Acting", "/BE2sdjpgsa2rNTFa66f7upkaOP.jpg", "Dune ve çağdaş bağımsız sinema yapımlarıyla öne çıkan Amerikalı-Fransız aktör.", "1995-12-27", "New York, ABD"),
        PersonItem(139, "Mads Mikkelsen", "Acting", "/ntwPvVNDQ6V2E8Y2bJ4m4L1xX1P.jpg", "Avrupa sineması ve Hollywood gerilimlerindeki güçlü rolleriyle tanınan Danimarkalı aktör.", "1965-11-22", "Kopenhag, Danimarka"),
        PersonItem(20738, "Song Kang-ho", "Acting", "/769f144b5e67d0b6c6137e4a31d.jpg", "Parazit ve Anılar'ın başrolü, Güney Kore sinemasının en önemli oyuncularından biri.", "1967-01-17", "Gimhae, Güney Kore"),
        PersonItem(1892, "Matt Damon", "Acting", "/elSlNgV8xVifsbHpFsqrPGxJToZ.jpg", "Bilim kurgu, gerilim ve dram türlerinde çok sayıda başrol üstlenmiş Amerikalı aktör.", "1970-10-08", "Cambridge, ABD"),
        PersonItem(5292, "Denzel Washington", "Acting", "/cEU2VN3314V6M0R1F2nB9R7tB3Z.jpg", "İki Oscar ödüllü Amerikalı aktör ve yönetmen.", "1954-12-28", "Mount Vernon, ABD"),
        PersonItem(17419, "Bryan Cranston", "Acting", "/7Jahy5LZX2Fo8fGJltMreAI49hC.jpg", "Breaking Bad'deki Walter White rolüyle efsaneleşen Amerikalı aktör.", "1956-03-07", "Hollywood, ABD"),
        PersonItem(1158, "Al Pacino", "Acting", "/2dGBb1fOcNdZjtQToVPFxXjm4ke.jpg", "Suç ve dram sinemasının efsanevi aktörü.", "1940-04-25", "New York, ABD"),
        PersonItem(6193, "Leonardo DiCaprio", "Acting", "/wo2hJpn04vbtmh0B9utCFdsQhxM.jpg", "Inception, Shutter Island ve The Revenant gibi yapımların başrol oyuncusu.", "1974-11-11", "Los Angeles, ABD"),
        PersonItem(8691, "Zoe Saldaña", "Acting", "/vQBwmsSOAd0JDaEcZ5p43J9xzsY.jpg", "Bilim kurgu ve aksiyon sinemasının önde gelen oyuncusu.", "1978-06-19", "Passaic, ABD"),
        PersonItem(73968, "Rebecca Ferguson", "Acting", "/lJloTOheuQSirSLXNA3JHsrMNfH.jpg", "Dune ve Silo dizilerindeki güçlü performanslarıyla tanınan İsveçli aktris.", "1983-10-19", "Stockholm, İsveç")
    )

    val mediaItems: List<MediaItem> = listOf(
        MediaItem(
            id = 27205,
            mediaType = MediaType.MOVIE,
            title = "Başlangıç (Inception)",
            originalTitle = "Inception",
            overview = "Zihinlerin en savunmasız olduğu rüya anında fikir çalma ve fikir yerleştirme görevi üstlenen bir ekibin katmanlı mücadelesi.",
            posterPath = "/edv5CZvWj09upOsy2Y6IwDhK8bt.jpg",
            backdropPath = "/8ZTVqvKDQ8emSGUEMjsS4yHAwrp.jpg",
            releaseDate = "2010-07-16",
            voteAverage = 8.4,
            voteCount = 36200,
            popularity = 148.0,
            runtimeMinutes = 148,
            originalLanguage = "en",
            originCountry = "US",
            genreIds = listOf(28, 878, 12),
            streamSources = emptyList()
        ),
        MediaItem(
            id = 157336,
            mediaType = MediaType.MOVIE,
            title = "Yıldızlararası (Interstellar)",
            originalTitle = "Interstellar",
            overview = "İnsanlığın geleceğini kurtarmak için bir solucan deliğinden geçerek yeni yaşanabilir gezegenler arayan astronotların öyküsü.",
            posterPath = "/gEU2QniE6E77NI6lCU6MxlNBvIx.jpg",
            backdropPath = "/xJHokMbljvjADYdit5fK5VQsXEG.jpg",
            releaseDate = "2014-11-07",
            voteAverage = 8.4,
            voteCount = 35100,
            popularity = 165.0,
            runtimeMinutes = 169,
            originalLanguage = "en",
            originCountry = "US",
            genreIds = listOf(12, 18, 878),
            streamSources = emptyList()
        ),
        MediaItem(
            id = 872585,
            mediaType = MediaType.MOVIE,
            title = "Oppenheimer",
            originalTitle = "Oppenheimer",
            overview = "Atom bombasının geliştirilme sürecine liderlik eden fizikçi J. Robert Oppenheimer'ın yükselişi ve vicdani hesaplaşması.",
            posterPath = "/8Gxv8gSFCU0XGDykEGv7zR1n2ua.jpg",
            backdropPath = "/fm6KqXpk3M2HVveHwCrBSSBaO0V.jpg",
            releaseDate = "2023-07-21",
            voteAverage = 8.1,
            voteCount = 9200,
            popularity = 174.0,
            runtimeMinutes = 180,
            originalLanguage = "en",
            originCountry = "US",
            genreIds = listOf(18, 36),
            streamSources = emptyList()
        ),
        MediaItem(
            id = 1124,
            mediaType = MediaType.MOVIE,
            title = "Prestij (The Prestige)",
            originalTitle = "The Prestige",
            overview = "19. yüzyıl Londra'sında iki sahne sihirbazının takıntılı rekabeti ve ölümcül sırları.",
            posterPath = "/bdN3gXuIZYaJP7ftKK2sU0nPtEA.jpg",
            backdropPath = "/yCn15R7r3r9c8sK6V4W7zE2F9lB.jpg",
            releaseDate = "2006-10-20",
            voteAverage = 8.2,
            voteCount = 15800,
            popularity = 98.0,
            runtimeMinutes = 130,
            originalLanguage = "en",
            originCountry = "US",
            genreIds = listOf(18, 9648, 878),
            streamSources = emptyList()
        ),
        MediaItem(
            id = 335984,
            mediaType = MediaType.MOVIE,
            title = "Blade Runner 2049",
            originalTitle = "Blade Runner 2049",
            overview = "Genç bir Blade Runner olan Memur K, toplumun kalıntılarını kaosa sürükleyebilecek eski bir sırrı keşfeder.",
            posterPath = "/gajva2L0rPYkEWjzgFlBXCAVBE5.jpg",
            backdropPath = "/ilRyazdMJwN05exqhwK4tMKBYZs.jpg",
            releaseDate = "2017-10-06",
            voteAverage = 7.6,
            voteCount = 13400,
            popularity = 112.0,
            runtimeMinutes = 164,
            originalLanguage = "en",
            originCountry = "US",
            genreIds = listOf(878, 18),
            streamSources = emptyList()
        ),
        MediaItem(
            id = 329865,
            mediaType = MediaType.MOVIE,
            title = "Geliş (Arrival)",
            originalTitle = "Arrival",
            overview = "Dünyaya inen gizemli uzay araçlarıyla iletişim kurmak için görevlendirilen dilbilimci Louise Banks'in zaman algısını değiştiren yolculuğu.",
            posterPath = "/x2FJsf1ElAgr63Y3PNPtJrcmpoe.jpg",
            backdropPath = "/yIZ1xendyqKvY3FGeeUYUd5X9Mm.jpg",
            releaseDate = "2016-11-11",
            voteAverage = 7.6,
            voteCount = 17600,
            popularity = 104.0,
            runtimeMinutes = 116,
            originalLanguage = "en",
            originCountry = "US",
            genreIds = listOf(18, 878, 9648),
            streamSources = emptyList()
        ),
        MediaItem(
            id = 438631,
            mediaType = MediaType.MOVIE,
            title = "Dune: Çöl Gezegeni",
            originalTitle = "Dune",
            overview = "Genç Paul Atreides, evrendeki en tehlikeli gezegen Arrakis'in kontrolü uğruna verilen iktidar savaşının ortasına düşer.",
            posterPath = "/d5NXSklXo0qyIYkgV94XAgMIckC.jpg",
            backdropPath = "/jYEW5xZkZk2WTrdbMGAPFuBqbDc.jpg",
            releaseDate = "2021-09-15",
            voteAverage = 7.8,
            voteCount = 12800,
            popularity = 140.0,
            runtimeMinutes = 155,
            originalLanguage = "en",
            originCountry = "US",
            genreIds = listOf(878, 12),
            streamSources = emptyList()
        ),
        MediaItem(
            id = 693134,
            mediaType = MediaType.MOVIE,
            title = "Dune: Çöl Gezegeni Bölüm İki",
            originalTitle = "Dune: Part Two",
            overview = "Paul Atreides, ailesini yok edenlere karşı Fremenlerle güçlerini birleştirirken kehanet ile intikam arasında seçim yapmak zorundadır.",
            posterPath = "/1pdfLvkbY9ohJlCjQH2CZjjYVvJ.jpg",
            backdropPath = "/xOMo8BRK7PfcJv9JCnx7s5hj0PX.jpg",
            releaseDate = "2024-02-27",
            voteAverage = 8.2,
            voteCount = 5800,
            popularity = 185.0,
            runtimeMinutes = 166,
            originalLanguage = "en",
            originCountry = "US",
            genreIds = listOf(878, 12),
            streamSources = emptyList()
        ),
        MediaItem(
            id = 146233,
            mediaType = MediaType.MOVIE,
            title = "Tutsak (Prisoners)",
            originalTitle = "Prisoners",
            overview = "Kızı ve arkadaşının kaybolmasının ardından adaleti kendi ellerine almaya karar veren bir babanın karanlık gerilimi.",
            posterPath = "/tuZhZ6biFMr5n9YSVuXHKIQ1O5r.jpg",
            backdropPath = "/63y4XsvLR7xtWzAQJcFTjB0bX0r.jpg",
            releaseDate = "2013-09-20",
            voteAverage = 8.1,
            voteCount = 11700,
            popularity = 88.0,
            runtimeMinutes = 153,
            originalLanguage = "en",
            originCountry = "US",
            genreIds = listOf(18, 53, 80),
            streamSources = emptyList()
        ),
        MediaItem(
            id = 496243,
            mediaType = MediaType.MOVIE,
            title = "Parazit (Parasite)",
            originalTitle = "Gisaengchung",
            overview = "Yoksul Kim ailesinin varlıklı Park ailesinin hayatına sızmasıyla tırmanan sınıfsal gerilim ve kara mizah.",
            posterPath = "/7IiTTgloJzvGI1TAYymCfbfl3vT.jpg",
            backdropPath = "/TU9NIjwzjoKPwQHoHshkFcQUCG.jpg",
            releaseDate = "2019-05-30",
            voteAverage = 8.5,
            voteCount = 18100,
            popularity = 122.0,
            runtimeMinutes = 133,
            originalLanguage = "ko",
            originCountry = "KR",
            genreIds = listOf(35, 53, 18),
            streamSources = emptyList()
        ),
        MediaItem(
            id = 11423,
            mediaType = MediaType.MOVIE,
            title = "Cinayet Günlüğü (Memories of Murder)",
            originalTitle = "Salinui chueok",
            overview = "1986 yılında Güney Kore'nin küçük bir kasabasında işlenen seri cinayetleri çözmeye çalışan iki dedektifin çarpıcı öyküsü.",
            posterPath = "/j9P5bI1z1n6V0sW6Y1W8lH4cS2Z.jpg",
            backdropPath = "/u4eR5h8S4R8hK1xX5tM7r6L2K8f.jpg",
            releaseDate = "2003-05-02",
            voteAverage = 8.1,
            voteCount = 3900,
            popularity = 54.0,
            runtimeMinutes = 132,
            originalLanguage = "ko",
            originCountry = "KR",
            genreIds = listOf(80, 18, 53),
            streamSources = emptyList()
        ),
        MediaItem(
            id = 670,
            mediaType = MediaType.MOVIE,
            title = "İhtiyar Delikanlı (Oldboy)",
            originalTitle = "Oldeuboi",
            overview = "Sebepsiz yere 15 yıl boyunca bir odada hapsedilen Oh Dae-su'nun serbest bırakıldıktan sonraki 5 günlük intikam arayışı.",
            posterPath = "/pWDtjs568ZfOTMbURQBYuT4Qxka.jpg",
            backdropPath = "/4y1cB5W9Y0N9gS4oE1P5j1vZ6M0.jpg",
            releaseDate = "2003-11-21",
            voteAverage = 8.3,
            voteCount = 8600,
            popularity = 76.0,
            runtimeMinutes = 120,
            originalLanguage = "ko",
            originCountry = "KR",
            genreIds = listOf(18, 53, 9648, 28),
            streamSources = emptyList()
        ),
        MediaItem(
            id = 705996,
            mediaType = MediaType.MOVIE,
            title = "Ayrılma Kararı (Decision to Leave)",
            originalTitle = "Heojil kyolshim",
            overview = "Bir dağ cinayetini araştıran uykusuz dedektifin, kurbanın gizemli eşine karşı geliştirdiği tehlikeli saplantı.",
            posterPath = "/N0rskx91eh6aWCOj47L3a2X0P8.jpg",
            backdropPath = "/1J4Q8B9R6C7X3T4M2L5K8P6W1X.jpg",
            releaseDate = "2022-06-29",
            voteAverage = 7.3,
            voteCount = 1200,
            popularity = 42.0,
            runtimeMinutes = 138,
            originalLanguage = "ko",
            originCountry = "KR",
            genreIds = listOf(80, 18, 9648),
            streamSources = emptyList()
        ),
        MediaItem(
            id = 807,
            mediaType = MediaType.MOVIE,
            title = "Yedi (Se7en)",
            originalTitle = "Se7en",
            overview = "Emekliliğine günler kalan deneyimli bir dedektif ile yeni ortağının, yedi ölümcül günahı işleyen bir katilin izini sürmesi.",
            posterPath = "/6yoghtyTpznpBik8EngEmJskVUO.jpg",
            backdropPath = "/d5iIlFn5s0ImszYzBPb8JPIfbXD.jpg",
            releaseDate = "1995-09-22",
            voteAverage = 8.4,
            voteCount = 20800,
            popularity = 109.0,
            runtimeMinutes = 127,
            originalLanguage = "en",
            originCountry = "US",
            genreIds = listOf(80, 9648, 53),
            streamSources = emptyList()
        ),
        MediaItem(
            id = 1949,
            mediaType = MediaType.MOVIE,
            title = "Zodyak (Zodiac)",
            originalTitle = "Zodiac",
            overview = "San Francisco Körfez Bölgesi'ni dehşete düşüren gizemli Zodyak katilini bulmaya takıntılı polislerin ve gazetecilerin yıllar süren takibi.",
            posterPath = "/6YmeO4pB7X5B1D1S5c7K3H8P4Z.jpg",
            backdropPath = "/2gR8S7Q3P4V1M6T2C8X5J4K2H7.jpg",
            releaseDate = "2007-03-02",
            voteAverage = 7.5,
            voteCount = 10200,
            popularity = 68.0,
            runtimeMinutes = 157,
            originalLanguage = "en",
            originCountry = "US",
            genreIds = listOf(80, 18, 9648, 53),
            streamSources = emptyList()
        ),
        MediaItem(
            id = 11324,
            mediaType = MediaType.MOVIE,
            title = "Zindan Adası (Shutter Island)",
            originalTitle = "Shutter Island",
            overview = "1954 yılında kaybolan bir hastayı soruşturmak için izole bir akıl hastanesi adasına giden iki federal polisin gerçeklikle sınanması.",
            posterPath = "/kve20tXwUZpu4GUX8l6X7Z4jmL6.jpg",
            backdropPath = "/2nqsOT2be6m5K9b4J2S7U9M5P8.jpg",
            releaseDate = "2010-02-14",
            voteAverage = 8.2,
            voteCount = 23800,
            popularity = 115.0,
            runtimeMinutes = 138,
            originalLanguage = "en",
            originCountry = "US",
            genreIds = listOf(18, 53, 9648),
            streamSources = emptyList()
        ),
        MediaItem(
            id = 640146,
            mediaType = MediaType.MOVIE,
            title = "Karanlık Orman (The Hunt)",
            originalTitle = "Jagten",
            overview = "Küçük bir Danimarka kasabasında haksız bir suçlamayla karşı karşıya kalan bir anaokulu öğretmeninin onur mücadelesi.",
            posterPath = "/j9P5bI1z1n6V0sW6Y1W8lH4cS2X.jpg",
            backdropPath = "/8G2K4H7B3R1L6S5C9V4M7D2F5.jpg",
            releaseDate = "2012-10-25",
            voteAverage = 8.1,
            voteCount = 4300,
            popularity = 49.0,
            runtimeMinutes = 115,
            originalLanguage = "da",
            originCountry = "DK",
            genreIds = listOf(18),
            streamSources = emptyList()
        ),
        MediaItem(
            id = 95396,
            mediaType = MediaType.TV,
            title = "Severance",
            originalTitle = "Severance",
            overview = "Çalışanların iş ve özel yaşam anılarını cerrahi olarak ayırdığı Lumon Industries'in ardındaki ürkütücü gerçekler.",
            posterPath = "/lFf6LLrQjYldcZItzOkGmMMigP7.jpg",
            backdropPath = "/ixgFmffmJOssAHx56bd7J2K0c0.jpg",
            releaseDate = "2022-02-17",
            voteAverage = 8.4,
            voteCount = 1900,
            popularity = 160.0,
            runtimeMinutes = 52,
            originalLanguage = "en",
            originCountry = "US",
            genreIds = listOf(18, 9648, 10765),
            streamSources = emptyList()
        ),
        MediaItem(
            id = 87108,
            mediaType = MediaType.TV,
            title = "Chernobyl",
            originalTitle = "Chernobyl",
            overview = "1986 Çernobil nükleer felaketinin perde arkasındaki fedakarlıkları, ihmalleri ve hakikat mücadelesini anlatan mini dizi.",
            posterPath = "/hlLXt2tOPT6RRnjiUmoxyG1LTFi.jpg",
            backdropPath = "/uL6Ad12W09L1sfuOE2pcQgG7BtM.jpg",
            releaseDate = "2019-05-06",
            voteAverage = 8.7,
            voteCount = 6400,
            popularity = 132.0,
            runtimeMinutes = 65,
            originalLanguage = "en",
            originCountry = "US",
            genreIds = listOf(18, 36),
            streamSources = emptyList()
        ),
        MediaItem(
            id = 1396,
            mediaType = MediaType.TV,
            title = "Breaking Bad",
            originalTitle = "Breaking Bad",
            overview = "Akciğer kanseri teşhisi konulan kimya öğretmeni Walter White'ın ailesinin geleceği için girdiği karanlık suç dünyası.",
            posterPath = "/ztkUQFLlC19CCMYHW9o1zWhJRNq.jpg",
            backdropPath = "/tsRy63Mu5cu8etL1X7ZLyf7UP1M.jpg",
            releaseDate = "2008-01-20",
            voteAverage = 8.9,
            voteCount = 14800,
            popularity = 195.0,
            runtimeMinutes = 48,
            originalLanguage = "en",
            originCountry = "US",
            genreIds = listOf(18, 80),
            streamSources = emptyList()
        ),
        MediaItem(
            id = 60059,
            mediaType = MediaType.TV,
            title = "Better Call Saul",
            originalTitle = "Better Call Saul",
            overview = "Küçük çaplı avukat Jimmy McGill'in ahlaki sınırları aşarak Saul Goodman'a dönüşümünün incelikli hikayesi.",
            posterPath = "/fC2HDm5t0kHl7mTm7jxMR31b7by.jpg",
            backdropPath = "/hPea3Qy5Gd6z4kJLUruBbwAH8Rm.jpg",
            releaseDate = "2015-02-08",
            voteAverage = 8.7,
            voteCount = 5400,
            popularity = 142.0,
            runtimeMinutes = 50,
            originalLanguage = "en",
            originCountry = "US",
            genreIds = listOf(80, 18),
            streamSources = emptyList()
        ),
        MediaItem(
            id = 125988,
            mediaType = MediaType.TV,
            title = "Silo",
            originalTitle = "Silo",
            overview = "Zehirli bir dünyadan korunmak için yer altındaki dev bir siloda yaşayan son on bin insanın gizemli kuralları sorgulayan mühendisi.",
            posterPath = "/c2OijvbFkiBW1on03J9W354B8Q3.jpg",
            backdropPath = "/n5FPNMJ0eRoiQrKGfUQQRAZeaxg.jpg",
            releaseDate = "2023-05-04",
            voteAverage = 8.2,
            voteCount = 1350,
            popularity = 145.0,
            runtimeMinutes = 50,
            originalLanguage = "en",
            originCountry = "US",
            genreIds = listOf(10765, 18),
            streamSources = emptyList()
        ),
        MediaItem(
            id = 67744,
            mediaType = MediaType.TV,
            title = "Mindhunter",
            originalTitle = "Mindhunter",
            overview = "1970'lerin sonunda FBI Davranış Bilimleri Birimi'nde seri katillerin zihnini çözerek suç profili çıkarma yöntemini başlatan iki ajan.",
            posterPath = "/fbKE87mojpIETWepSbD5Qt741fp.jpg",
            backdropPath = "/x6E8H4K3D9T8R1N5M7J2S4K9P6.jpg",
            releaseDate = "2017-10-13",
            voteAverage = 8.1,
            voteCount = 2600,
            popularity = 94.0,
            runtimeMinutes = 55,
            originalLanguage = "en",
            originCountry = "US",
            genreIds = listOf(18, 80),
            streamSources = emptyList()
        )
    )

    val credits: List<MediaCredit> = buildList {
        val peopleById = people.associateBy { it.id }
        fun addCredit(
            mediaId: Int,
            type: MediaType,
            personId: Int,
            role: PersonRole,
            job: String,
            order: Int = 0
        ) {
            val person = peopleById[personId] ?: return
            add(
                MediaCredit(
                    mediaId = mediaId,
                    mediaType = type,
                    personId = personId,
                    personName = person.name,
                    profilePath = person.profilePath,
                    role = role,
                    jobTitle = job,
                    billingOrder = order
                )
            )
        }

        // Nolan universe (interconnected with Cillian Murphy, Christian Bale, Matt Damon, DiCaprio)
        addCredit(27205, MediaType.MOVIE, 525, PersonRole.DIRECTOR, "Director")
        addCredit(27205, MediaType.MOVIE, 525, PersonRole.WRITER, "Screenplay")
        addCredit(27205, MediaType.MOVIE, 6193, PersonRole.ACTOR, "Actor", order = 0)
        addCredit(27205, MediaType.MOVIE, 2037, PersonRole.ACTOR, "Actor", order = 2)

        addCredit(157336, MediaType.MOVIE, 525, PersonRole.DIRECTOR, "Director")
        addCredit(157336, MediaType.MOVIE, 525, PersonRole.WRITER, "Writer")
        addCredit(157336, MediaType.MOVIE, 1892, PersonRole.ACTOR, "Actor", order = 3)
        addCredit(157336, MediaType.MOVIE, 1190668, PersonRole.ACTOR, "Actor", order = 5)

        addCredit(872585, MediaType.MOVIE, 525, PersonRole.DIRECTOR, "Director")
        addCredit(872585, MediaType.MOVIE, 525, PersonRole.WRITER, "Screenplay")
        addCredit(872585, MediaType.MOVIE, 2037, PersonRole.ACTOR, "Actor", order = 0)
        addCredit(872585, MediaType.MOVIE, 1892, PersonRole.ACTOR, "Actor", order = 2)

        addCredit(1124, MediaType.MOVIE, 525, PersonRole.DIRECTOR, "Director")
        addCredit(1124, MediaType.MOVIE, 3894, PersonRole.ACTOR, "Actor", order = 0)

        // Denis Villeneuve universe (Timothée Chalamet, Rebecca Ferguson)
        addCredit(335984, MediaType.MOVIE, 137427, PersonRole.DIRECTOR, "Director")
        addCredit(329865, MediaType.MOVIE, 137427, PersonRole.DIRECTOR, "Director")
        addCredit(438631, MediaType.MOVIE, 137427, PersonRole.DIRECTOR, "Director")
        addCredit(438631, MediaType.MOVIE, 137427, PersonRole.WRITER, "Screenplay")
        addCredit(438631, MediaType.MOVIE, 1190668, PersonRole.ACTOR, "Actor", order = 0)
        addCredit(438631, MediaType.MOVIE, 73968, PersonRole.ACTOR, "Actor", order = 1)

        addCredit(693134, MediaType.MOVIE, 137427, PersonRole.DIRECTOR, "Director")
        addCredit(693134, MediaType.MOVIE, 137427, PersonRole.WRITER, "Screenplay")
        addCredit(693134, MediaType.MOVIE, 1190668, PersonRole.ACTOR, "Actor", order = 0)
        addCredit(693134, MediaType.MOVIE, 73968, PersonRole.ACTOR, "Actor", order = 2)

        addCredit(146233, MediaType.MOVIE, 137427, PersonRole.DIRECTOR, "Director")

        // Korean cinema (Bong Joon-ho, Park Chan-wook, Song Kang-ho)
        addCredit(496243, MediaType.MOVIE, 21684, PersonRole.DIRECTOR, "Director")
        addCredit(496243, MediaType.MOVIE, 21684, PersonRole.WRITER, "Screenplay")
        addCredit(496243, MediaType.MOVIE, 20738, PersonRole.ACTOR, "Actor", order = 0)

        addCredit(11423, MediaType.MOVIE, 21684, PersonRole.DIRECTOR, "Director")
        addCredit(11423, MediaType.MOVIE, 21684, PersonRole.WRITER, "Writer")
        addCredit(11423, MediaType.MOVIE, 20738, PersonRole.ACTOR, "Actor", order = 0)

        addCredit(670, MediaType.MOVIE, 10099, PersonRole.DIRECTOR, "Director")
        addCredit(670, MediaType.MOVIE, 10099, PersonRole.WRITER, "Screenplay")
        addCredit(705996, MediaType.MOVIE, 10099, PersonRole.DIRECTOR, "Director")
        addCredit(705996, MediaType.MOVIE, 10099, PersonRole.WRITER, "Writer")

        // Fincher & others
        addCredit(807, MediaType.MOVIE, 7467, PersonRole.DIRECTOR, "Director")
        addCredit(1949, MediaType.MOVIE, 7467, PersonRole.DIRECTOR, "Director")
        addCredit(67744, MediaType.TV, 7467, PersonRole.DIRECTOR, "Director")

        addCredit(11324, MediaType.MOVIE, 6193, PersonRole.ACTOR, "Actor", order = 0)
        addCredit(640146, MediaType.MOVIE, 139, PersonRole.ACTOR, "Actor", order = 0)

        // TV Creators
        addCredit(95396, MediaType.TV, 1372692, PersonRole.CREATOR, "Creator")
        addCredit(87108, MediaType.TV, 1224143, PersonRole.CREATOR, "Creator")
        addCredit(1396, MediaType.TV, 66633, PersonRole.CREATOR, "Creator")
        addCredit(1396, MediaType.TV, 17419, PersonRole.ACTOR, "Actor", order = 0)
        addCredit(60059, MediaType.TV, 66633, PersonRole.CREATOR, "Creator")
        addCredit(125988, MediaType.TV, 73968, PersonRole.ACTOR, "Actor", order = 0)
    }

    /**
     * Initial user interactions so the offline engine immediately demonstrates:
     * - Watched & Rated works (Nolan, Villeneuve, Bong Joon-ho, Fincher)
     * - In-progress item for "Kaldığın Yerden Devam Et" rail
     * - Watchlist items (strictly isolated from watched analytics)
     */
    fun initialInteractions(nowMs: Long = System.currentTimeMillis()): List<UserMediaInteraction> = listOf(
        UserMediaInteraction(
            mediaId = 27205, // Inception
            mediaType = MediaType.MOVIE,
            isWatched = true,
            inWatchlist = false,
            userRating = 9.5f,
            progressPositionMs = 0L,
            progressDurationMs = 0L,
            updatedAtMs = nowMs - 3 * 86_400_000L
        ),
        UserMediaInteraction(
            mediaId = 438631, // Dune
            mediaType = MediaType.MOVIE,
            isWatched = true,
            inWatchlist = false,
            userRating = 9.0f,
            progressPositionMs = 0L,
            progressDurationMs = 0L,
            updatedAtMs = nowMs - 5 * 86_400_000L
        ),
        UserMediaInteraction(
            mediaId = 496243, // Parasite
            mediaType = MediaType.MOVIE,
            isWatched = true,
            inWatchlist = false,
            userRating = 9.2f,
            progressPositionMs = 0L,
            progressDurationMs = 0L,
            updatedAtMs = nowMs - 7 * 86_400_000L
        ),
        UserMediaInteraction(
            mediaId = 1396, // Breaking Bad
            mediaType = MediaType.TV,
            isWatched = true,
            inWatchlist = false,
            userRating = 9.6f,
            progressPositionMs = 0L,
            progressDurationMs = 0L,
            updatedAtMs = nowMs - 9 * 86_400_000L
        ),
        UserMediaInteraction(
            mediaId = 157336, // Interstellar (In Progress -> Continue Watching!)
            mediaType = MediaType.MOVIE,
            isWatched = false,
            inWatchlist = false,
            userRating = null,
            progressPositionMs = 1_840_000L, // ~30 min
            progressDurationMs = 10_140_000L,
            updatedAtMs = nowMs - 3_600_000L
        ),
        UserMediaInteraction(
            mediaId = 95396, // Severance (Watchlist — isolated from watched analytics)
            mediaType = MediaType.TV,
            isWatched = false,
            inWatchlist = true,
            userRating = null,
            progressPositionMs = 0L,
            progressDurationMs = 0L,
            updatedAtMs = nowMs - 86_400_000L
        )
    )

    fun initialFavoritePeople(nowMs: Long = System.currentTimeMillis()): List<FavoritePerson> = listOf(
        FavoritePerson(
            personId = 137427,
            name = "Denis Villeneuve",
            primaryRoleLabel = "Yönetmen",
            profilePath = "/zdDx9Xs93UIrJdyZ3yA878x5Q4t.jpg",
            addedAtMs = nowMs - 10 * 86_400_000L
        ),
        FavoritePerson(
            personId = 2037,
            name = "Cillian Murphy",
            primaryRoleLabel = "Oyuncu",
            profilePath = "/llkbyWKwpfowZ6C8peBjIV9jj99.jpg",
            addedAtMs = nowMs - 4 * 86_400_000L
        )
    )
}
