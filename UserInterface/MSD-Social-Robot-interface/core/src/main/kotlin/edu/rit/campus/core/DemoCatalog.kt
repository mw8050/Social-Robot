package edu.rit.campus.core

/** Names and building abbreviations are sourced from RIT; all service schedules below are illustrative. */
object DemoCatalog {
    val value = CampusCatalog(
        places = listOf(
            Place("sau", "Student Alumni Union", "SAU", "Student life", "A central gathering place for the campus community.", listOf("union", "welcome", "student center")),
            Place("wallace", "Wallace Library", "WAL", "Study", "Explore library resources and spaces for studying.", listOf("books", "library", "study")),
            Place("shed", "The SHED", "SHED", "Study", "Student Hall for Exploration and Development: a home for hands-on learning.", listOf("makerspace", "making", "innovation")),
            Place("golisano", "Golisano Hall", "GOL", "Academic", "Find Golisano Hall on the official campus map.", listOf("computing", "computer", "software")),
            Place("gordon", "Gordon Field House", "GOR", "Recreation", "A campus venue for recreation, athletics and large events.", listOf("gym", "fitness", "sports", "field house")),
            Place("monroe", "Monroe Hall", "MON", "Dining", "Home to Artesano Bakery & Café and other campus services.", listOf("artesano", "coffee", "cafe", "food")),
        ),
        dining = listOf(
            DiningLocation("artesano", "Artesano Bakery & Café", "Coffee & bakery", "Monroe Hall · MON", "Coffee, pastries and a place to take a break.", "7:30 AM – 5:30 PM", true, listOf("Coffee", "Breakfast"), "https://www.rit.edu/dining/location/artesano-bakery-cafe"),
            DiningLocation("beanz", "Beanz", "Coffee shop", "See official location details", "A coffee stop for your campus day.", "7:30 AM – 10:00 PM", true, listOf("Coffee", "Snacks"), "https://www.rit.edu/dining/locations"),
            DiningLocation("commons", "The Commons", "Restaurant", "CSD / 55", "Explore another dining option on campus.", "2:00 PM – 11:00 PM", false, listOf("Meals"), "https://www.rit.edu/dining/locations"),
            DiningLocation("deli", "Ctrl Alt DELi", "Grab & go", "See official location details", "Grab-and-go food and beverages between classes.", "7:30 AM – 5:00 PM", true, listOf("Meals", "Snacks"), "https://www.rit.edu/dining/locations"),
        ).map { location ->
            location.copy(sampleMenu = when (location.id) {
                "artesano" -> listOf(
                    MenuItem("Iced latte", "Espresso and milk over ice.", "Coffee"),
                    MenuItem("Butter croissant", "A flaky pastry for a coffee break.", "Sweet"),
                    MenuItem("Breakfast sandwich", "An example of a savory morning option.", "Savory"),
                )
                "beanz" -> listOf(
                    MenuItem("Cold brew", "A chilled coffee option.", "Coffee"),
                    MenuItem("Vanilla latte", "Espresso with a touch of vanilla.", "Coffee"),
                    MenuItem("Blueberry muffin", "A sample bakery snack.", "Sweet"),
                )
                "commons" -> listOf(
                    MenuItem("Grain bowl", "Grains and seasonal vegetables.", "Savory"),
                    MenuItem("Flatbread", "A sample oven-baked lunch option.", "Savory"),
                    MenuItem("Chocolate brownie", "A sweet finish to a meal.", "Sweet"),
                )
                else -> listOf(
                    MenuItem("Deli sandwich", "An example of a grab-and-go lunch.", "Savory"),
                    MenuItem("Garden wrap", "A sample wrap with vegetables.", "Savory"),
                    MenuItem("Oatmeal cookie", "A sample afternoon snack.", "Sweet"),
                )
            })
        },
        shuttles = listOf(
            ShuttleRoute("sample-campus", "Campus connection", "An example of how a campus route will appear.", listOf("Example stop A", "Example stop B", "Example stop C"), listOf("10:00 AM", "10:20 AM", "10:40 AM")),
            ShuttleRoute("sample-retail", "Off-campus connection", "An example of how an off-campus route will appear.", listOf("Example campus stop", "Example retail stop", "Example return stop"), listOf("11:00 AM", "12:00 PM", "1:00 PM")),
        ),
        resources = listOf(
            CampusResource("visit", "Your first visit", "VISITORS", "Find official campus visit information and planning resources.", "https://www.rit.edu/visit"),
            CampusResource("life", "Find your community", "CAMPUS LIFE", "Discover student organizations, activities and campus life.", "https://www.rit.edu/campuslife/"),
            CampusResource("events", "What's happening", "EVENTS", "Explore RIT's official events calendar. Event listings are not live in this demo.", "https://www.rit.edu/events"),
            CampusResource("access", "Accessibility resources", "ACCESSIBILITY", "Find RIT's official accessibility information and resources.", "https://www.rit.edu/accessibility/"),
        )
    )
}
