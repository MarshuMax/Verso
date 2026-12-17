locale-name = English

library-count = { $count ->
    [one] { $count } book
   *[other] { $count } books
}
