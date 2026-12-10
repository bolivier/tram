(ns tram.e2e.hello-test
  (:require [clojure.test :refer [deftest is use-fixtures]]
            [tram.e2e.harness :as e2e]))

(use-fixtures :each e2e/with-fresh-state)

(deftest renders-a-page-test
  (e2e/with-page [page]
    (e2e/visit! page :route/hello)
    (let [heading (e2e/get-by-role page :heading {:name "Hello, world"})]
      (is (eventually (= "Hello, world" (e2e/text heading))))
      (is (eventually (= "greeting" (e2e/attribute heading :class)))))))
