(ns antq.util.maven-test
  (:require
   [antq.impl.resolver :as resolver]
   [antq.log :as log]
   [antq.test-helper :as h]
   [antq.test-report]
   [antq.util.maven :as sut]
   [clojure.java.io :as io]
   [clojure.string :as str]
   [clojure.test :as t]
   [matcher-combinators.matchers :as m]
   [matcher-combinators.test])
  (:import
   java.util.UUID))

(def ^:private test-pom-file
  (io/file (io/resource "util/maven/pom.xml")))

(t/deftest snapshot?-test
  (t/are [expected in] (= expected (sut/snapshot? in))
    false ""
    false "foo"
    true "foo-snapshot"
    true "foo-SnapShot"
    true "foo-SNAPSHOT"
    true "2.5-20240101.120000-1"))

(t/deftest read-pom-test
  (t/is (match?
         (m/nested-equals
          {:url "https://github.com/clj-commons/antq"
           :scm-url "https://github.com/clj-commons/antq"})
         (sut/read-pom test-pom-file)))

  (t/testing "surrounding whitespace is trimmed"
    (h/with-temp-file [f "<project><url>\n  https://example.com\n</url></project>"]
                      (t/is (match?
                             (m/nested-equals {:url "https://example.com" :scm-url nil})
                             (sut/read-pom f))))))

(t/deftest get-local-versions-test
  (let [dummy-file (io/file (io/resource "util/maven/maven-metadata-local.xml"))
        non-existing-file (io/file "/tmp" (str (UUID/randomUUID)))]
    (t/testing "valid maven-metadata-local.xml"
      (with-redefs [io/file (constantly dummy-file)]
        (t/is (match? ["8.0.0" "9.0.0"]
                      (#'sut/get-local-versions* 'com.github.liquidz/antq)))))

    (t/testing "non-existing file"
      (with-redefs [io/file (constantly non-existing-file)]
        (t/is (nil? (#'sut/get-local-versions* 'com.github.liquidz/antq)))))

    (t/testing "non-existing file"
      (with-redefs [io/file (constantly dummy-file)
                    resolver/parse-xml (fn [& _] (throw (ex-info "test" {})))]
        (t/is (nil? (#'sut/get-local-versions* 'com.github.liquidz/antq)))))))

(t/deftest pom-url-test
  (t/are [expected repo-url dep-name] (= expected (sut/pom-url repo-url dep-name "1.0"))
    "https://repo.example.com/foo/bar/1.0/bar-1.0.pom" "https://repo.example.com/" "foo/bar"
    "https://repo.example.com/foo/bar/1.0/bar-1.0.pom" "https://repo.example.com" "foo/bar"
    "https://repo.example.com/foo/bar/1.0/bar-1.0.pom" "https://repo.example.com//" "foo/bar"
    "https://repo.example.com/foo/foo/1.0/foo-1.0.pom" "https://repo.example.com/" "foo"
    "https://repo.example.com/foo/bar/1.0/bar-1.0.pom" "https://repo.example.com/" "foo/bar$natives-linux"
    "https://repo.example.com/com/github/foo/next.jdbc/1.0/next.jdbc-1.0.pom"
    "https://repo.example.com/" "com.github.foo/next.jdbc"))

(t/deftest release-date-test
  (let [calls (atom [])
        date (java.time.Instant/parse "2026-10-20T08:20:13Z")
        repos (array-map "first" {:url "https://one.example.com"}
                         "no-url" {}
                         "second" {:url "https://two.example.com"})]
    (with-redefs [sut/last-modified (fn [url]
                                      (swap! calls conj url)
                                      (when (str/starts-with? url "https://two.") date))]
      (t/testing "the first repository that has a date wins"
        (t/is (= date (sut/release-date repos "release-date/test1" "1.0")))
        (t/is (match?
               (m/nested-equals
                ["https://one.example.com/release-date/test1/1.0/test1-1.0.pom"
                 "https://two.example.com/release-date/test1/1.0/test1-1.0.pom"])
               @calls)))

      (t/testing "memoized"
        (reset! calls [])
        (sut/release-date repos "release-date/test1" "1.0")
        (t/is (empty? @calls)))

      (t/testing "no repository has a date: a warning, shown with --verbose"
        (t/is (match? {:ret nil
                       :logged []}
                      (h/with-log-capture
                       (binding [log/*verbose* false]
                         (sut/release-date (dissoc repos "second") "release-date/test2" "1.0")))))

        (t/is (match?
               {:ret nil
                :logged [{:level :debug
                          :msg "Failed to get the release date of release-date/test3 1.0 from the repositories first, no-url"}]}
               (h/with-log-capture
                (binding [log/*verbose* true]
                  (sut/release-date (dissoc repos "second") "release-date/test3" "1.0")))))))))
