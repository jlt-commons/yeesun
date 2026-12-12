(ns antq.tag-sha-test
  (:require
   [antq.tag-sha :as sut]
   [clojure.test :as t]))

(t/deftest matching-tag-test
  (let [tags {"v1.0.0" "abc1234ffff" "v1.1.0" "def5678ffff"}]
    (t/is (= "v1.0.0" (sut/matching-tag tags "abc1234")))
    (t/is (nil? (sut/matching-tag tags "abc123")))
    (t/is (nil? (sut/matching-tag tags "0000000"))))
  (t/testing "several tags on one commit: highest wins"
    (t/is (= "v0.2.0"
             (sut/matching-tag {"v0.1.0" "abc1234ffff"
                                "0.1.0" "abc1234ffff"
                                "v0.2.0" "abc1234ffff"}
                               "abc1234")))))
