(ns antq.tag-sha-test
  (:require
   [antq.dep.clojure :as dep.clj]
   [antq.tag-sha :as sut]
   [antq.util.git :as u.git]
   [clojure.string :as str]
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

(t/deftest matching-tag-ambiguous-test
  (t/testing "a short prefix shared by two commits names no tag"
    (t/is (nil? (sut/matching-tag {"v1.0.0" "abc1234aaaa" "v2.0.0" "abc1234bbbb"} "abc1234"))))
  (t/testing "a longer pin picks out one of them"
    (t/is (= "v1.0.0" (sut/matching-tag {"v1.0.0" "abc1234aaaa" "v2.0.0" "abc1234bbbb"} "abc1234aaaa"))))
  (t/testing "a full 40-char pin equal to a tag commit"
    (let [full (apply str (repeat 40 "a"))]
      (t/is (= "v1.0.0" (sut/matching-tag {"v1.0.0" full} full)))))
  (t/testing "a pin longer than the tag commit"
    (t/is (nil? (sut/matching-tag {"v1.0.0" "abc1234"} "abc1234ffff")))))

(def ^:private deps-edn
  (str "{:deps {foo/bar {:git/url \"https://example.com/bar\" :git/sha \"abc1234ffff\"}\n"
       "        foo/baz {:git/url \"https://example.com/baz\" :git/sha \"1111111ffff\"}\n"
       "        foo/qux {:git/url \"https://example.com/qux\" :git/sha \"2222222ffff\"}}}\n"))

(t/deftest tag-bare-shas!-test
  (let [f (java.io.File/createTempFile "tag-bare-shas" ".edn")
        _ (spit f deps-edn)
        load-deps #(vec (dep.clj/load-deps (.getPath f)))
        commits {"https://example.com/bar" {"v1.0.0" "abc1234ffff"}
                 "https://example.com/baz" {"v1.0.0" "9999999ffff"}}]
    (try
      (with-redefs [u.git/tag-commits (fn [url] (get commits url))]
        (t/testing "without :upgrade nothing is written"
          (let [res (sut/tag-bare-shas! (load-deps) {})]
            (t/is (= {"foo/bar" "taggable" "foo/baz" "no-tag" "foo/qux" "tags-unreadable"}
                     (into {} (map (juxt :name :result)) res)))
            (t/is (= "v1.0.0" (:tag (first (filter #(= "foo/bar" (:name %)) res)))))
            (t/is (= deps-edn (slurp f)))))
        (t/testing "with :upgrade the tag is written"
          (let [res (sut/tag-bare-shas! (load-deps) {:upgrade true})]
            (t/is (= "tagged" (:result (first (filter #(= "foo/bar" (:name %)) res)))))
            (t/is (str/includes? (slurp f) ":git/tag \"v1.0.0\" :git/sha \"abc1234ffff\""))))
        (t/testing "a second run has nothing left to tag"
          (let [res (sut/tag-bare-shas! (load-deps) {:upgrade true})]
            (t/is (not-any? #(contains? #{"tagged" "taggable"} (:result %)) res)))))
      (finally (.delete f)))))

(t/deftest tag-bare-shas!-lookup-throws-test
  (let [f (java.io.File/createTempFile "tag-bare-shas" ".edn")
        _ (spit f deps-edn)
        deps (vec (dep.clj/load-deps (.getPath f)))]
    (try
      (with-redefs [u.git/tag-commits (fn [url]
                                        (case url
                                          "https://example.com/bar" {"v1.0.0" "abc1234ffff"}
                                          "https://example.com/baz" (throw (ex-info "timeout" {}))
                                          nil))]
        (let [res (sut/tag-bare-shas! deps {:upgrade true})]
          (t/is (= {"foo/bar" "tagged" "foo/baz" "tags-unreadable" "foo/qux" "tags-unreadable"}
                   (into {} (map (juxt :name :result)) res)))
          (t/is (str/includes? (slurp f) ":git/tag \"v1.0.0\" :git/sha \"abc1234ffff\""))))
      (finally (.delete f)))))
